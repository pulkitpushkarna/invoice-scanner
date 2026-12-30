package com.invoicescanner.invoice;

import java.nio.file.Files;
import java.nio.file.Path;

import com.invoicescanner.StubOllama;
import com.invoicescanner.TestcontainersConfiguration;
import com.invoicescanner.security.AccessTokens;
import org.bson.Document;
import org.bson.types.Decimal128;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.AbstractMockHttpServletRequestBuilder;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Runs the whole app against a real MongoDB in Docker and a stub in place of Ollama. */
@SpringBootTest(properties = { "security.client-id=" + AccessTokens.CLIENT_ID })
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class InvoiceApiTests {

	private static final StubOllama OLLAMA = new StubOllama();

	private static final String GOOD = """
			{"handwritten": false, "vendorName": "Acme", "customerName": "Contoso", "invoiceNumber": "A-1", "invoiceDateText": "1 May 2026",
			 "invoiceDate": "2026-05-01", "dueDate": null, "currency": "EUR",
			 "lineItems": [{"description": "Work", "quantity": 2, "rateBeforeTax": 10.10, "amount": 20.20}],
			 "subtotal": 20.20, "tax": 4.04, "total": 24.24}""";

	@Autowired
	private MockMvc mvc;

	@Autowired
	private MongoTemplate mongo;

	private String token;

	@DynamicPropertySource
	static void ollama(DynamicPropertyRegistry registry) {
		registry.add("ollama.base-url", OLLAMA::url);
	}

	@AfterAll
	static void stop() {
		OLLAMA.close();
	}

	@BeforeEach
	void prepare() throws Exception {
		token = AccessTokens.bearer(mvc, "invoices:read invoices:write");
		mongo.remove(new Query(), Invoice.class);
	}

	@Test
	void storesAnInvoiceAndReturnsIt() throws Exception {
		OLLAMA.answer(GOOD);
		String location = upload("digital.pdf").andExpect(status().isCreated())
			.andExpect(jsonPath("$.status").value("COMPLETED"))
			.andExpect(jsonPath("$.sourceType").value("DIGITAL"))
			.andExpect(jsonPath("$.pageCount").value(2))
			.andExpect(jsonPath("$.model").value("qwen3-vl:8b-instruct"))
			.andReturn()
			.getResponse()
			.getHeader("Location");

		perform(get(location))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.data.invoiceDate").value("2026-05-01"))
			.andExpect(jsonPath("$.data.lineItems[0].amount").value(20.20));

		Document data = mongo.getCollection("invoices").find().first().get("data", Document.class);
		assertThat(data.get("total")).isEqualTo(Decimal128.parse("24.24"));
		assertThat(data.get("invoiceDate")).isEqualTo("2026-05-01");
	}

	@Test
	void tellsScannedFromHandwrittenAndFlagsProblems() throws Exception {
		OLLAMA.answer(GOOD);
		upload("scanned.pdf").andExpect(jsonPath("$.sourceType").value("SCANNED"));

		OLLAMA.answer(GOOD.replace("\"handwritten\": false", "\"handwritten\": true").replace("24.24", "42.24"));
		upload("handwritten.jpg").andExpect(status().isCreated())
			.andExpect(jsonPath("$.sourceType").value("HANDWRITTEN"))
			.andExpect(jsonPath("$.status").value("NEEDS_REVIEW"))
			.andExpect(jsonPath("$.reviewReasons[0]").value("subtotal + tax + round-off does not equal total"));
	}

	@Test
	void storesAndReportsAFailedExtraction() throws Exception {
		OLLAMA.answer("not json");
		upload("handwritten.jpg").andExpect(status().isBadGateway())
			.andExpect(jsonPath("$.detail").value("The model returned invalid JSON"))
			.andExpect(jsonPath("$.invoiceId").isNotEmpty());

		perform(get("/api/invoices").param("status", "FAILED"))
			.andExpect(jsonPath("$.content", hasSize(1)))
			.andExpect(jsonPath("$.content[0].error").value("The model returned invalid JSON"));
	}

	@Test
	void triesAFlaggedPhotoAgainButKeepsTheFirstReadingIfNotBetter() throws Exception {
		OLLAMA.answer(GOOD.replace("24.24", "42.24"));
		int before = OLLAMA.requests();
		upload("handwritten.jpg").andExpect(jsonPath("$.status").value("NEEDS_REVIEW"));
		assertThat(OLLAMA.requests() - before).isEqualTo(2);
		upload("scanned.pdf").andExpect(jsonPath("$.status").value("NEEDS_REVIEW"));
		assertThat(OLLAMA.requests() - before).isEqualTo(3);
	}

	@Test
	void takesABetterSecondReadingUnlessItFillsInAnUnreadableTotal() throws Exception {
		OLLAMA.answerInTurn(GOOD.replace("24.24", "42.24"), GOOD);
		upload("handwritten.jpg").andExpect(jsonPath("$.status").value("COMPLETED"));
		OLLAMA.answerInTurn(GOOD.replace("24.24", "null"), GOOD);
		upload("handwritten.jpg").andExpect(jsonPath("$.status").value("NEEDS_REVIEW"))
			.andExpect(jsonPath("$.data.total").isEmpty());
	}

	@Test
	void listsNewestFirstInPagesAndFiltersByStatus() throws Exception {
		for (String number : new String[] { "A-1", "A-2", "A-3" }) {
			OLLAMA.answer(GOOD.replace("A-1", number));
			upload("handwritten.jpg").andExpect(status().isCreated());
		}
		perform(get("/api/invoices").param("size", "2"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.content", hasSize(2)))
			.andExpect(jsonPath("$.content[0].data.invoiceNumber").value("A-3"))
			.andExpect(jsonPath("$.page.totalElements").value(3));
		perform(get("/api/invoices").param("status", "NEEDS_REVIEW"))
			.andExpect(jsonPath("$.content", hasSize(0)));
	}

	@Test
	void rejectsBadRequests() throws Exception {
		perform(multipart("/api/invoices").file(new MockMultipartFile("file", "a.pdf", "application/pdf",
				"plain text".getBytes())))
			.andExpect(status().isUnsupportedMediaType())
			.andExpect(jsonPath("$.detail", containsString("PDF, PNG and JPEG")));
		perform(multipart("/api/invoices")).andExpect(status().isBadRequest());
		perform(get("/api/invoices/unknown")).andExpect(status().isNotFound());
		perform(get("/api/invoices").param("status", "NOPE")).andExpect(status().isBadRequest());
		assertThat(mongo.getCollection("invoices").countDocuments()).isZero();
	}

	private ResultActions perform(AbstractMockHttpServletRequestBuilder<?> request) throws Exception {
		return mvc.perform(request.header("Authorization", token));
	}

	private ResultActions upload(String sample) throws Exception {
		return perform(multipart("/api/invoices").file(
					new MockMultipartFile("file", sample, null, Files.readAllBytes(Path.of("samples", sample)))));
	}

}
