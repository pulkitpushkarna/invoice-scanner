package com.invoicescanner.extraction;

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.concurrent.Executors;

import javax.imageio.ImageIO;

import com.invoicescanner.document.InvoiceDocument;
import com.invoicescanner.document.InvoiceDocument.ImagePage;
import com.invoicescanner.document.InvoiceDocument.TextPage;
import com.invoicescanner.extraction.ExtractionException.Reason;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import software.amazon.awssdk.auth.credentials.AnonymousCredentialsProvider;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;

/** Uses the real AWS SDK against a local server that answers like Bedrock. */
class BedrockInvoiceExtractorTests {

	private static final JsonMapper MAPPER = new JsonMapper();

	private static final String ANSWER = """
			{"handwritten": false, "vendorName": "Acme", "invoiceNumber": "007", "lineItems": [], "total": 0.15}""";

	private static final InvoiceDocument DOCUMENT = new InvoiceDocument(
			List.of(new TextPage("first page", new byte[] { 9 }), new ImagePage(new byte[] { 1, 2, 3 })));

	private HttpServer server;

	private BedrockInvoiceExtractor extractor;

	private volatile int status = 200;

	private volatile String errorType;

	private volatile String body;

	private volatile Duration delay = Duration.ZERO;

	private volatile String path;

	private volatile JsonNode request;

	@BeforeEach
	void start() throws IOException {
		server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
		server.setExecutor(Executors.newVirtualThreadPerTaskExecutor());
		server.createContext("/", exchange -> {
			path = exchange.getRequestURI().getPath();
			request = MAPPER.readTree(exchange.getRequestBody().readAllBytes());
			try {
				Thread.sleep(delay);
			}
			catch (InterruptedException ex) {
				Thread.currentThread().interrupt();
			}
			byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
			exchange.getResponseHeaders().add("Content-Type", "application/json");
			if (errorType != null) {
				exchange.getResponseHeaders().add("x-amzn-ErrorType", errorType);
			}
			exchange.sendResponseHeaders(status, bytes.length);
			exchange.getResponseBody().write(bytes);
			exchange.close();
		});
		server.start();
		// Long enough for the SDK's own retries.
		extractor = extractor(Duration.ofSeconds(30));
	}

	private BedrockInvoiceExtractor extractor(Duration timeout) {
		BedrockProperties properties = new BedrockProperties("ap-south-1", "test-model", timeout, 256);
		return new BedrockInvoiceExtractor(properties,
				BedrockInvoiceExtractor.client(properties)
					.endpointOverride(URI.create("http://127.0.0.1:" + server.getAddress().getPort()))
					.credentialsProvider(AnonymousCredentialsProvider.create())
					.build(),
				new ModelAnswerParser(MAPPER));
	}

	@AfterEach
	void stop() {
		extractor.close();
		server.stop(0);
	}

	@Test
	void sendsEveryPageWithTheSchemaAndReadsTheAnswer() {
		answer(ANSWER, "end_turn");
		Extraction extraction = extractor.extract(DOCUMENT);

		assertThat(extraction.data().vendorName()).isEqualTo("Acme");
		assertThat(extraction.data().total()).isEqualByComparingTo("0.15");
		assertThat(path).isEqualTo("/model/test-model/converse");
		assertThat(request.at("/system/0/text").asString()).contains("Never guess", "\"otherCharges\"");
		assertThat(request.at("/inferenceConfig/maxTokens").asInt()).isEqualTo(256);
		assertThat(request.at("/inferenceConfig/temperature").asDouble()).isZero();
		assertThat(request.at("/messages/0/content/1/image/format").asString()).isEqualTo("png");
		assertThat(request.at("/messages/0/content/1/image/source/bytes").asString()).isEqualTo("AQID");
		assertThat(request.at("/messages/0/content/2/text").asString()).contains("Page 1 of 2", "first page",
				"See image 2");
	}

	@Test
	void ignoresTextAroundTheJson() {
		answer("Here it is:\n```json\n" + ANSWER + "\n```", "end_turn");
		assertThat(extractor.extract(DOCUMENT).data().invoiceNumber()).isEqualTo("007");
	}

	@Test
	void sendsAnImageThatIsTooLargeAsJpeg() throws IOException {
		// Noise does not compress, so this PNG is over the limit.
		BufferedImage noise = new BufferedImage(1300, 1300, BufferedImage.TYPE_INT_RGB);
		Random random = new Random(1);
		for (int i = 0; i < 1300 * 1300; i++) {
			noise.setRGB(i % 1300, i / 1300, random.nextInt());
		}
		ByteArrayOutputStream png = new ByteArrayOutputStream();
		ImageIO.write(noise, "png", png);
		assertThat(png.size()).isGreaterThan(BedrockInvoiceExtractor.MAX_IMAGE_BYTES);

		answer(ANSWER, "end_turn");
		extractor.extract(new InvoiceDocument(List.of(new ImagePage(png.toByteArray()))));
		JsonNode image = request.at("/messages/0/content/0/image");
		assertThat(image.at("/format").asString()).isEqualTo("jpeg");
		byte[] sent = Base64.getDecoder().decode(image.at("/source/bytes").asString());
		assertThat(sent).hasSizeLessThanOrEqualTo(BedrockInvoiceExtractor.MAX_IMAGE_BYTES).startsWith(0xFF, 0xD8);
	}

	@Test
	void rejectsUnusableAnswers() {
		answer("Sorry, I cannot", "end_turn");
		assertFails(Reason.INVALID_RESPONSE, "invalid JSON");
		answer("{}", "end_turn");
		assertFails(Reason.INVALID_RESPONSE, "missing required fields");
		answer(ANSWER, "max_tokens");
		assertFails(Reason.INVALID_RESPONSE, "cut off");
		status = 200;
		body = "{}";
		assertFails(Reason.INVALID_RESPONSE, "invalid JSON");
	}

	@Test
	void explainsErrorsWithoutRepeatingWhatAwsSays() {
		error(403, "AccessDeniedException");
		assertFails(Reason.UNAVAILABLE, "permissions");
		error(404, "ResourceNotFoundException");
		assertFails(Reason.UNAVAILABLE, "does not have the model test-model in ap-south-1");
		error(400, "ValidationException");
		assertFails(Reason.INVALID_RESPONSE, "rejected the request");
		error(429, "ThrottlingException");
		assertFails(Reason.UNAVAILABLE, "busy");
		error(403, "UnrecognizedClientException");
		assertFails(Reason.UNAVAILABLE, "credentials");
	}

	@Test
	void reportsATimeout() {
		answer(ANSWER, "end_turn");
		delay = Duration.ofSeconds(3);
		extractor.close();
		extractor = extractor(Duration.ofSeconds(1));
		assertFails(Reason.TIMEOUT, "did not answer within 1 seconds");
	}

	@Test
	void reportsThatBedrockCannotBeReached() {
		server.stop(0);
		assertFails(Reason.UNAVAILABLE, "connection");
	}

	private void answer(String text, String stopReason) {
		status = 200;
		errorType = null;
		body = MAPPER.writeValueAsString(Map.of("output",
				Map.of("message",
						Map.of("role", "assistant", "content", List.of(Map.of("text", text)))),
				"stopReason", stopReason, "usage",
				Map.of("inputTokens", 10, "outputTokens", 5, "totalTokens", 15)));
	}

	private void error(int status, String type) {
		this.status = status;
		this.errorType = type;
		this.body = "{\"message\": \"arn:aws:iam::123456789012:role/secret\"}";
	}

	private void assertFails(Reason reason, String message) {
		assertThatExceptionOfType(ExtractionException.class).isThrownBy(() -> extractor.extract(DOCUMENT))
			.withMessageContaining(message)
			.satisfies(ex -> assertThat(ex.reason()).isEqualTo(reason))
			.satisfies(ex -> assertThat(ex.getMessage()).doesNotContain("arn:"));
	}

}
