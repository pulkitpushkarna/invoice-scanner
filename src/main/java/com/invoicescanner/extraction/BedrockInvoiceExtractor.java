package com.invoicescanner.extraction;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.stream.Collectors;

import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.stream.ImageOutputStream;

import com.invoicescanner.document.InvoiceDocument;
import com.invoicescanner.extraction.ExtractionException.Reason;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import software.amazon.awssdk.core.SdkBytes;
import software.amazon.awssdk.core.exception.ApiCallTimeoutException;
import software.amazon.awssdk.core.exception.SdkException;
import software.amazon.awssdk.http.apache5.Apache5HttpClient;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.bedrockruntime.BedrockRuntimeClient;
import software.amazon.awssdk.services.bedrockruntime.BedrockRuntimeClientBuilder;
import software.amazon.awssdk.services.bedrockruntime.model.AccessDeniedException;
import software.amazon.awssdk.services.bedrockruntime.model.ContentBlock;
import software.amazon.awssdk.services.bedrockruntime.model.ConversationRole;
import software.amazon.awssdk.services.bedrockruntime.model.ConverseRequest;
import software.amazon.awssdk.services.bedrockruntime.model.ConverseResponse;
import software.amazon.awssdk.services.bedrockruntime.model.ImageBlock;
import software.amazon.awssdk.services.bedrockruntime.model.ImageFormat;
import software.amazon.awssdk.services.bedrockruntime.model.ImageSource;
import software.amazon.awssdk.services.bedrockruntime.model.InferenceConfiguration;
import software.amazon.awssdk.services.bedrockruntime.model.Message;
import software.amazon.awssdk.services.bedrockruntime.model.ModelTimeoutException;
import software.amazon.awssdk.services.bedrockruntime.model.ResourceNotFoundException;
import software.amazon.awssdk.services.bedrockruntime.model.StopReason;
import software.amazon.awssdk.services.bedrockruntime.model.SystemContentBlock;
import software.amazon.awssdk.services.bedrockruntime.model.ThrottlingException;
import software.amazon.awssdk.services.bedrockruntime.model.ValidationException;

/**
 * Sends all pages of an invoice to a model in Amazon Bedrock in one request. Bedrock cannot constrain
 * the answer of Qwen3 VL to a JSON schema, so the schema is part of the instructions instead.
 */
class BedrockInvoiceExtractor implements InvoiceExtractor, AutoCloseable {

	private static final Logger log = LoggerFactory.getLogger(BedrockInvoiceExtractor.class);

	/** Bedrock accepts images of up to 3.75 MB. */
	static final int MAX_IMAGE_BYTES = 3_750_000;

	private static final String SYSTEM = InvoicePrompt.INSTRUCTIONS
			+ "\nAnswer with one JSON object and nothing else: no explanation and no Markdown. Include every required "
			+ "field, with null where there is no value. The object must match this JSON schema:\n" + InvoicePrompt.SCHEMA;

	private final BedrockProperties properties;

	private final BedrockRuntimeClient client;

	private final ModelAnswerParser parser;

	BedrockInvoiceExtractor(BedrockProperties properties, BedrockRuntimeClient client, ModelAnswerParser parser) {
		this.properties = properties;
		this.client = client;
		this.parser = parser;
	}

	static BedrockRuntimeClientBuilder client(BedrockProperties properties) {
		return BedrockRuntimeClient.builder()
			.region(Region.of(properties.region()))
			// By default a connection is given up after 30 seconds of silence, which a long invoice can exceed.
			.httpClientBuilder(Apache5HttpClient.builder()
				.connectionTimeout(Duration.ofSeconds(5))
				.socketTimeout(properties.timeout()))
			// Includes the SDK's own retries, for example when Bedrock is busy.
			.overrideConfiguration(override -> override.apiCallTimeout(properties.timeout()));
	}

	@Override
	public String model() {
		return properties.model();
	}

	@Override
	public Extraction extract(InvoiceDocument document) {
		long start = System.nanoTime();
		ConverseResponse response = call(request(document));
		log.info("{} read {} page(s) in {} ms ({} prompt tokens, {} output tokens)", properties.model(),
				document.pageCount(), (System.nanoTime() - start) / 1_000_000,
				response.usage() == null ? null : response.usage().inputTokens(),
				response.usage() == null ? null : response.usage().outputTokens());
		if (response.stopReason() == StopReason.MAX_TOKENS) {
			throw new ExtractionException(Reason.INVALID_RESPONSE,
					"The model's answer was cut off; the invoice may have too many rows", null);
		}
		return parser.parse(json(text(response)));
	}

	private ConverseRequest request(InvoiceDocument document) {
		List<ContentBlock> content = new ArrayList<>();
		for (InvoiceDocument.Page page : document.pages()) {
			content.add(ContentBlock.fromImage(image(page.png())));
		}
		content.add(ContentBlock.fromText(InvoicePrompt.describe(document)));
		return ConverseRequest.builder()
			.modelId(properties.model())
			.system(SystemContentBlock.fromText(SYSTEM))
			.messages(Message.builder().role(ConversationRole.USER).content(content).build())
			.inferenceConfig(InferenceConfiguration.builder()
				.temperature(0f)
				.maxTokens(properties.maxOutputTokens())
				.build())
			.build();
	}

	private ConverseResponse call(ConverseRequest request) {
		try {
			return client.converse(request);
		}
		// Messages from AWS can name the account and its roles, so they only go to the log, as the cause.
		catch (ApiCallTimeoutException | ModelTimeoutException ex) {
			throw new ExtractionException(Reason.TIMEOUT,
					"Amazon Bedrock did not answer within " + properties.timeout().toSeconds() + " seconds", ex);
		}
		catch (AccessDeniedException ex) {
			throw new ExtractionException(Reason.UNAVAILABLE,
					"Amazon Bedrock refused access to the model; check the app's AWS permissions", ex);
		}
		catch (ResourceNotFoundException ex) {
			throw new ExtractionException(Reason.UNAVAILABLE,
					"Amazon Bedrock does not have the model " + properties.model() + " in " + properties.region(), ex);
		}
		catch (ThrottlingException ex) {
			throw new ExtractionException(Reason.UNAVAILABLE, "Amazon Bedrock is busy; try again in a minute", ex);
		}
		catch (ValidationException ex) {
			throw new ExtractionException(Reason.INVALID_RESPONSE,
					"Amazon Bedrock rejected the request; the log has the reason", ex);
		}
		catch (SdkException ex) {
			throw new ExtractionException(Reason.UNAVAILABLE,
					"Amazon Bedrock could not be used; check the app's AWS credentials and connection", ex);
		}
	}

	private static String text(ConverseResponse response) {
		if (response.output() == null || response.output().message() == null) {
			return "";
		}
		return response.output()
			.message()
			.content()
			.stream()
			.map(ContentBlock::text)
			.filter(Objects::nonNull)
			.collect(Collectors.joining());
	}

	/** Nothing forces the model to leave out a Markdown fence or a sentence around the JSON. */
	private static String json(String answer) {
		int start = answer.indexOf('{');
		int end = answer.lastIndexOf('}');
		return start < 0 || end < start ? answer : answer.substring(start, end + 1);
	}

	/** Photos can be too large as PNG, and lose nothing readable as a JPEG of high quality. */
	private static ImageBlock image(byte[] png) {
		byte[] bytes = png;
		for (float quality = 0.92f; bytes.length > MAX_IMAGE_BYTES && quality > 0.5f; quality -= 0.1f) {
			bytes = jpeg(png, quality);
		}
		return ImageBlock.builder()
			.format(bytes == png ? ImageFormat.PNG : ImageFormat.JPEG)
			.source(ImageSource.fromBytes(SdkBytes.fromByteArrayUnsafe(bytes)))
			.build();
	}

	private static byte[] jpeg(byte[] png, float quality) {
		ImageWriter writer = ImageIO.getImageWritersByFormatName("jpeg").next();
		ByteArrayOutputStream bytes = new ByteArrayOutputStream();
		try (ImageOutputStream out = ImageIO.createImageOutputStream(bytes)) {
			writer.setOutput(out);
			ImageWriteParam settings = writer.getDefaultWriteParam();
			settings.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
			settings.setCompressionQuality(quality);
			writer.write(null, new IIOImage(ImageIO.read(new ByteArrayInputStream(png)), null, null), settings);
		}
		catch (IOException ex) {
			throw new UncheckedIOException(ex);
		}
		finally {
			writer.dispose();
		}
		return bytes.toByteArray();
	}

	@Override
	public void close() {
		client.close();
	}

}
