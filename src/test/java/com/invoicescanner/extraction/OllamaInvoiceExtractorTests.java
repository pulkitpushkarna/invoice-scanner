package com.invoicescanner.extraction;

import java.math.BigDecimal;
import java.net.URI;
import java.time.Duration;
import java.time.LocalDate;
import java.util.List;

import com.invoicescanner.StubOllama;
import com.invoicescanner.document.InvoiceDocument;
import com.invoicescanner.document.InvoiceDocument.ImagePage;
import com.invoicescanner.document.InvoiceDocument.TextPage;
import com.invoicescanner.extraction.ExtractionException.Reason;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;

class OllamaInvoiceExtractorTests {

	private static final String ANSWER = """
			{"handwritten": true, "vendorName": " Acme ", "customerGstin": "27 aapfu0939f1zv", "invoiceNumber": "007", "invoiceDateText": "1 May 2026",
			 "invoiceDate": "2026-05-01", "dueDate": null, "currency": "eur",
			 "lineItems": [{"description": "Work", "quantity": 1.5, "rateBeforeTax": 0.10, "amount": 0.15}],
			 "subtotal": 0.15, "tax": null, "total": 0.15}""";

	private static final InvoiceDocument DOCUMENT = new InvoiceDocument(
			List.of(new TextPage("first page", new byte[] { 9 }), new ImagePage(new byte[] { 1, 2, 3 })));

	private final StubOllama ollama = new StubOllama();

	private final OllamaInvoiceExtractor extractor = extractor(ollama.url());

	@AfterEach
	void stop() {
		ollama.close();
	}

	@Test
	void sendsEveryPageWithTheSchemaAndReadsTheAnswer() {
		ollama.answer(ANSWER);
		Extraction extraction = extractor.extract(DOCUMENT);

		assertThat(extraction.handwritten()).isTrue();
		assertThat(extraction.data().vendorName()).isEqualTo("Acme");
		assertThat(extraction.data().invoiceNumber()).isEqualTo("007");
		assertThat(extraction.data().invoiceDate()).isEqualTo(LocalDate.of(2026, 5, 1));
		assertThat(extraction.data().currency()).isEqualTo("EUR");
		assertThat(extraction.data().total()).isEqualByComparingTo(new BigDecimal("0.15"));

		JsonNode request = ollama.lastRequest();
		assertThat(request.at("/model").asString()).isEqualTo("test-model");
		assertThat(request.at("/truncate").asBoolean(true)).isFalse();
		assertThat(request.at("/format/properties/lineItems/type").asString()).isEqualTo("array");
		assertThat(request.at("/messages/1/content").asString()).contains("Page 1 of 2", "first page", "See image 2");
		assertThat(request.at("/messages/1/images/1").asString()).isEqualTo("AQID");
	}

	@Test
	void turnsImpossibleDatesAndCurrenciesIntoNull() {
		ollama.answer(ANSWER.replace("2026-05-01", "2026-02-30").replace("\"eur\"", "\"$\"").replace("\"007\"",
				"\"null\""));
		var data = extractor.extract(DOCUMENT).data();
		assertThat(data.invoiceDate()).isNull();
		assertThat(data.currency()).isNull();
		assertThat(data.invoiceNumber()).isNull();
	}

	@Test
	void readsIndianDatesDayFirst() {
		ollama.answer(ANSWER.replace("1 May 2026", "12-09-2026").replace("2026-05-01", "2026-12-09").replace("eur",
				"INR"));
		var data = extractor.extract(DOCUMENT).data();
		assertThat(data.invoiceDate()).isEqualTo(LocalDate.of(2026, 9, 12));
		assertThat(data.customerGstin()).isEqualTo("27AAPFU0939F1ZV");
		assertThat(data.lineItems().getFirst().taxableAmount()).isEqualByComparingTo("0.15");
	}

	@Test
	void prefersThePrintedTaxableAmountOverTheSubtotal() {
		ollama.answer(ANSWER.replace("\"subtotal\": 0.15", "\"taxableAmount\": 0.15, \"subtotal\": 0.18"));
		assertThat(extractor.extract(DOCUMENT).data().subtotal()).isEqualByComparingTo("0.15");
	}

	@Test
	void doesNotAcceptAGstinAsTheInvoiceNumber() {
		ollama.answer(ANSWER.replace("\"007\"", "\"27AAPFUS939F1ZV\""));
		assertThat(extractor.extract(DOCUMENT).data().invoiceNumber()).isNull();
	}

	@Test
	void addsOtherChargesOnceAndDropsAVendorGstinThatIsTheCustomers() {
		ollama.answer(ANSWER.replace("\"subtotal\"", """
				"otherCharges": [{"description": "Freight", "amount": 5}], "vendorGstin": "27AAPFU0939F1ZV", "subtotal\""""));
		Extraction extraction = extractor.extract(DOCUMENT);
		assertThat(extraction.data().lineItems()).hasSize(2);
		assertThat(extraction.data().vendorGstin()).isNull();
		assertThat(extraction.vendorGstinUncertain()).isTrue();
	}

	@Test
	void movesTheVendorGstinBackFromTheInvoiceNumber() {
		ollama.answer(ANSWER.replace("\"007\"", "\"07AAPFU0939F1ZX\", \"vendorGstin\": \"27AAPFU0939F1ZV\""));
		Extraction extraction = extractor.extract(DOCUMENT);
		assertThat(extraction.data().vendorGstin()).isEqualTo("07AAPFU0939F1ZX");
		assertThat(extraction.data().invoiceNumber()).isNull();
		assertThat(extraction.vendorGstinUncertain()).isFalse();
	}

	@Test
	void usesTheOnlyRateGiven() {
		ollama.answer(ANSWER.replace("\"rateBeforeTax\": 0.10", "\"rateInclTax\": 0.10, \"rateBeforeTax\": null"));
		assertThat(extractor.extract(DOCUMENT).data().lineItems().getFirst().unitPrice()).isEqualByComparingTo("0.10");
	}

	@Test
	void rejectsUnusableAnswers() {
		ollama.answer("Sorry, I cannot");
		assertFails(extractor, Reason.INVALID_RESPONSE, "invalid JSON");
		ollama.answer("{}");
		assertFails(extractor, Reason.INVALID_RESPONSE, "missing required fields");
		ollama.answer(ANSWER.replace("\"total\": 0.15", "\"total\": 1e400"));
		assertFails(extractor, Reason.INVALID_RESPONSE, "implausible number");
		ollama.answer(ANSWER, "length");
		assertFails(extractor, Reason.INVALID_RESPONSE, "cut off");
		ollama.respond(200, "<html>");
		assertFails(extractor, Reason.INVALID_RESPONSE, "unreadable");
		ollama.respond(500, "{\"error\": \"boom\"}");
		assertFails(extractor, Reason.INVALID_RESPONSE, "status 500: {\"error\": \"boom\"}");
	}

	@Test
	void explainsAMissingModel() {
		ollama.respond(404, "{\"error\": \"model not found\"}");
		assertFails(extractor, Reason.UNAVAILABLE, "ollama pull test-model");
	}

	@Test
	void reportsATimeout() {
		ollama.answer(ANSWER);
		ollama.delay(Duration.ofSeconds(3));
		assertFails(extractor, Reason.TIMEOUT, "did not answer within 1 seconds");
	}

	@Test
	void reportsThatOllamaIsDown() {
		ollama.close();
		assertFails(extractor, Reason.UNAVAILABLE, "cannot be reached");
	}

	private static void assertFails(OllamaInvoiceExtractor extractor, Reason reason, String message) {
		assertThatExceptionOfType(ExtractionException.class).isThrownBy(() -> extractor.extract(DOCUMENT))
			.withMessageContaining(message)
			.satisfies(ex -> assertThat(ex.reason()).isEqualTo(reason));
	}

	private static OllamaInvoiceExtractor extractor(String url) {
		JsonMapper mapper = new JsonMapper();
		return new OllamaInvoiceExtractor(
				new OllamaProperties(URI.create(url), "test-model", Duration.ofSeconds(1), 4096, 256),
				new ModelAnswerParser(mapper), mapper);
	}

}
