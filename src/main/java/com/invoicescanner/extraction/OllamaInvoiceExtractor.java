package com.invoicescanner.extraction;

import java.net.http.HttpClient;
import java.net.http.HttpConnectTimeoutException;
import java.net.http.HttpTimeoutException;
import java.time.Duration;
import java.util.Base64;
import java.util.List;
import java.util.Map;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.invoicescanner.document.InvoiceDocument;
import com.invoicescanner.extraction.ExtractionException.Reason;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

/** Sends all pages of an invoice to Ollama in one request, with the answer constrained to a JSON schema. */
class OllamaInvoiceExtractor implements InvoiceExtractor {

	private static final Logger log = LoggerFactory.getLogger(OllamaInvoiceExtractor.class);

	private final OllamaProperties properties;

	private final ModelAnswerParser parser;

	private final RestClient client;

	private final JsonNode schema;

	OllamaInvoiceExtractor(OllamaProperties properties, ModelAnswerParser parser, JsonMapper mapper) {
		this.properties = properties;
		this.parser = parser;
		this.schema = mapper.readTree(InvoicePrompt.SCHEMA);
		JdkClientHttpRequestFactory requests = new JdkClientHttpRequestFactory(
				HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build());
		requests.setReadTimeout(properties.timeout());
		this.client = RestClient.builder()
			.baseUrl(properties.baseUrl().toString())
			.requestFactory(requests)
			.build();
	}

	private record ChatResponse(Message message, @JsonProperty("done_reason") String doneReason,
			@JsonProperty("prompt_eval_count") Integer promptTokens, @JsonProperty("eval_count") Integer outputTokens) {
	}

	private record Message(String content) {
	}

	@Override
	public String model() {
		return properties.model();
	}

	@Override
	public Extraction extract(InvoiceDocument document) {
		long start = System.nanoTime();
		ChatResponse response = call(request(document));
		if (response == null || response.message() == null || response.message().content() == null) {
			throw new ExtractionException(Reason.INVALID_RESPONSE, "Ollama returned an empty answer", null);
		}
		log.info("{} read {} page(s) in {} ms ({} prompt tokens, {} output tokens)", properties.model(),
				document.pageCount(), (System.nanoTime() - start) / 1_000_000, response.promptTokens(),
				response.outputTokens());
		if ("length".equals(response.doneReason())) {
			throw new ExtractionException(Reason.INVALID_RESPONSE,
					"The model's answer was cut off; raise OLLAMA_MAX_OUTPUT_TOKENS or OLLAMA_CONTEXT_LENGTH", null);
		}
		return parser.parse(response.message().content());
	}

	private Map<String, Object> request(InvoiceDocument document) {
		List<String> images = document.pages()
			.stream()
			.map(page -> Base64.getEncoder().encodeToString(page.png()))
			.toList();
		return Map.of("model", properties.model(), "stream", false,
				// Without this, Ollama silently drops input that does not fit the context.
				"truncate", false, "format", schema, "messages",
				List.of(Map.of("role", "system", "content", InvoicePrompt.INSTRUCTIONS),
						Map.of("role", "user", "content", InvoicePrompt.describe(document), "images", images)),
				"options", Map.of("temperature", 0, "num_ctx", properties.contextLength(), "num_predict",
						properties.maxOutputTokens()));
	}

	private ChatResponse call(Map<String, Object> request) {
		try {
			return client.post()
				.uri("/api/chat")
				.contentType(MediaType.APPLICATION_JSON)
				.body(request)
				.retrieve()
				.body(ChatResponse.class);
		}
		catch (ResourceAccessException ex) {
			if (ex.getCause() instanceof HttpTimeoutException && !(ex.getCause() instanceof HttpConnectTimeoutException)) {
				throw new ExtractionException(Reason.TIMEOUT,
						"Ollama did not answer within " + properties.timeout().toSeconds() + " seconds", ex);
			}
			throw new ExtractionException(Reason.UNAVAILABLE,
					"Ollama cannot be reached at " + properties.baseUrl() + "; check that it is running", ex);
		}
		catch (RestClientResponseException ex) {
			if (ex.getStatusCode() == HttpStatus.NOT_FOUND) {
				throw new ExtractionException(Reason.UNAVAILABLE, "Ollama does not have the model " + properties.model()
						+ "; run: ollama pull " + properties.model(), ex);
			}
			throw new ExtractionException(Reason.INVALID_RESPONSE,
					"Ollama rejected the request with status " + ex.getStatusCode().value() + ": " + reason(ex), ex);
		}
		catch (RestClientException ex) {
			throw new ExtractionException(Reason.INVALID_RESPONSE, "Ollama returned an unreadable response", ex);
		}
	}

	/** Ollama puts the reason in a short JSON body, for example that the input exceeds the context. */
	private static String reason(RestClientResponseException ex) {
		String body = ex.getResponseBodyAsString();
		return body.substring(0, Math.min(body.length(), 300));
	}

}
