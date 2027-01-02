package com.invoicescanner.account;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import com.invoicescanner.StubOllama;
import com.invoicescanner.TestcontainersConfiguration;
import com.invoicescanner.invoice.Invoice;
import com.invoicescanner.invoice.InvoiceData;
import com.invoicescanner.invoice.InvoiceStatus;
import com.invoicescanner.invoice.SourceType;
import com.invoicescanner.security.AccessTokens;
import com.invoicescanner.statement.StatementPdf;
import com.jayway.jsonpath.JsonPath;
import org.bson.Document;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.web.util.UriComponentsBuilder;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.startsWith;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.xpath;

/** Companies, their users, and what each of them may see. Signs in the way the web app does. */
@SpringBootTest(properties = { "security.client-id=" + AccessTokens.CLIENT_ID, "security.web-url=http://localhost:5173" })
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class CompanyTests {

	private static final StubOllama OLLAMA = new StubOllama();

	private static final String GSTIN_ACME = "07AAAAA0000A1Z4";

	private static final String GSTIN_SELLER = "07BBBBB1111B1ZP";

	private static final String PASSWORD = UUID.randomUUID().toString();

	private static final String VERIFIER = "test-verifier-0123456789-0123456789-0123456789";

	@Autowired
	private MockMvc mvc;

	@Autowired
	private MongoTemplate mongo;

	@DynamicPropertySource
	static void ollama(DynamicPropertyRegistry registry) {
		registry.add("ollama.base-url", OLLAMA::url);
	}

	@AfterAll
	static void stop() {
		OLLAMA.close();
	}

	@BeforeEach
	void clear() {
		for (String collection : new String[] { "companies", "users", "invoices", "bankStatements",
				"bankTransactions" }) {
			mongo.remove(new Query(), collection);
		}
	}

	@Test
	void registersACompanyWhoseAdminManagesUploaders() throws Exception {
		register("Acme", "admin@acme.test").andExpect(status().isCreated())
			.andExpect(jsonPath("$.role").value("ADMIN"))
			.andExpect(jsonPath("$.passwordHash").doesNotExist());
		String admin = signIn("Admin@Acme.test");
		mvc.perform(get("/api/me").header("Authorization", admin))
			.andExpect(jsonPath("$.companyName").value("Acme"))
			.andExpect(jsonPath("$.user.email").value("admin@acme.test"));

		String id = add(admin, "uploader@acme.test");
		String uploader = signIn("uploader@acme.test");
		mvc.perform(get("/api/invoices").header("Authorization", uploader)).andExpect(status().isOk());
		mvc.perform(get("/api/users").header("Authorization", admin)).andExpect(jsonPath("$", hasSize(2)));

		mvc.perform(delete("/api/users/" + id).header("Authorization", admin)).andExpect(status().isNoContent());
		// The token has not expired, but the user is gone.
		mvc.perform(get("/api/invoices").header("Authorization", uploader)).andExpect(status().isUnauthorized());
		mvc.perform(get("/api/users").header("Authorization", admin)).andExpect(jsonPath("$", hasSize(1)));
	}

	@Test
	void anUploaderCannotManageUsers() throws Exception {
		register("Acme", "admin@acme.test");
		String admin = signIn("admin@acme.test");
		String id = add(admin, "uploader@acme.test");
		String uploader = signIn("uploader@acme.test");
		mvc.perform(get("/api/users").header("Authorization", uploader)).andExpect(status().isForbidden());
		mvc.perform(newUser(uploader, "other@acme.test")).andExpect(status().isForbidden());
		mvc.perform(delete("/api/users/" + id).header("Authorization", uploader)).andExpect(status().isForbidden());
	}

	@Test
	void theAdminCannotBeDeleted() throws Exception {
		String body = register("Acme", "admin@acme.test").andReturn().getResponse().getContentAsString();
		mvc.perform(delete("/api/users/" + JsonPath.read(body, "$.id")).header("Authorization", signIn("admin@acme.test")))
			.andExpect(status().isConflict());
	}

	@Test
	void companiesDoNotSeeEachOther() throws Exception {
		register("Acme", "admin@acme.test");
		register("Globex", "admin@globex.test");
		String acme = signIn("admin@acme.test");
		String globex = signIn("admin@globex.test");
		String acmeUser = add(acme, "uploader@acme.test");
		String uploader = signIn("uploader@acme.test");

		OLLAMA.answer("not json");
		String failed = mvc
			.perform(multipart("/api/invoices")
				.file(new MockMultipartFile("file", "digital.pdf", null, Files.readAllBytes(Path.of("samples/digital.pdf"))))
				.header("Authorization", uploader))
			.andExpect(status().isBadGateway())
			.andReturn()
			.getResponse()
			.getContentAsString();
		String invoice = "/api/invoices/" + JsonPath.read(failed, "$.invoiceId");

		mvc.perform(get(invoice).header("Authorization", acme))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.uploadedBy").value("Some User"));
		mvc.perform(get("/api/invoices").header("Authorization", acme)).andExpect(jsonPath("$.content", hasSize(1)));
		mvc.perform(get(invoice).header("Authorization", globex)).andExpect(status().isNotFound());
		mvc.perform(get("/api/invoices").header("Authorization", globex)).andExpect(jsonPath("$.content", hasSize(0)));
		mvc.perform(get("/api/invoices").param("status", "FAILED").header("Authorization", globex))
			.andExpect(jsonPath("$.content", hasSize(0)));

		mvc.perform(get("/api/users").header("Authorization", globex)).andExpect(jsonPath("$", hasSize(1)));
		mvc.perform(delete("/api/users/" + acmeUser).header("Authorization", globex)).andExpect(status().isNotFound());

		String machine = AccessTokens.bearer(mvc, "invoices:read");
		mvc.perform(get("/api/invoices").header("Authorization", machine)).andExpect(jsonPath("$.content", hasSize(1)));
	}

	@Test
	void theUploaderAloneCanFollowTheStagesOfAnUpload() throws Exception {
		register("Acme", "admin@acme.test");
		String admin = signIn("admin@acme.test");
		add(admin, "uploader@acme.test");
		String uploader = signIn("uploader@acme.test");
		String path = "/api/invoices/progress/" + UUID.randomUUID();
		mvc.perform(get(path).header("Authorization", uploader)).andExpect(jsonPath("$.stage").isEmpty());

		// Most values are missing, so the photo is flagged and read again.
		OLLAMA.answer("{\"handwritten\": true, \"vendorName\": \"Acme\", \"lineItems\": []}");
		OLLAMA.delay(Duration.ofSeconds(1));
		Thread upload = Thread.ofVirtual().start(() -> {
			try {
				mvc.perform(multipart("/api/invoices")
					.file(new MockMultipartFile("file", "a.jpg", null,
							Files.readAllBytes(Path.of("samples/handwritten.jpg"))))
					.param("uploadId", path.substring(path.lastIndexOf('/') + 1))
					.header("Authorization", uploader));
			}
			catch (Exception ex) {
				throw new IllegalStateException(ex);
			}
		});
		Set<String> stages = new LinkedHashSet<>();
		while (upload.isAlive()) {
			String stage = JsonPath.read(mvc.perform(get(path).header("Authorization", uploader))
				.andReturn()
				.getResponse()
				.getContentAsString(), "$.stage");
			if (stage != null) {
				stages.add(stage);
			}
			mvc.perform(get(path).header("Authorization", admin)).andExpect(jsonPath("$.stage").isEmpty());
			Thread.sleep(20);
		}
		assertThat(stages).containsSubsequence("READING", "CHECKING");
		mvc.perform(get(path).header("Authorization", uploader)).andExpect(jsonPath("$.stage").isEmpty());
		mvc.perform(get("/api/invoices").header("Authorization", admin)).andExpect(jsonPath("$.content", hasSize(1)));
	}

	@Test
	void flagsAnInvoiceThatTheCompanyUploadedBefore() throws Exception {
		register("Acme", "admin@acme.test");
		register("Globex", "admin@globex.test");
		String acme = signIn("admin@acme.test");
		String invoice = """
				{"handwritten": false, "vendorName": "Paper Ltd", "customerName": "Acme", "invoiceNumber": "INV/1 (a)",
				 "invoiceDateText": "1 May 2026", "invoiceDate": "2026-05-01", "currency": "EUR",
				 "lineItems": [{"description": "Work", "quantity": 2, "rateBeforeTax": 10.10, "amount": 20.20}],
				 "subtotal": 20.20, "tax": 4.04, "total": 24.24}""";
		OLLAMA.answer(invoice);
		upload(acme, "first.jpg").andExpect(jsonPath("$.status").value("COMPLETED"));

		OLLAMA.answer(invoice.replace("INV/1 (a)", "inv/1(A)"));
		int before = OLLAMA.requests();
		upload(acme, "second.jpg").andExpect(status().isCreated())
			.andExpect(jsonPath("$.status").value("NEEDS_REVIEW"))
			.andExpect(jsonPath("$.reviewReasons", hasSize(1)))
			.andExpect(jsonPath("$.reviewReasons[0]")
				.value("possible duplicate: this invoice was already uploaded as \"first.jpg\""));
		// Reading the photo again would not help.
		assertThat(OLLAMA.requests() - before).isEqualTo(1);

		OLLAMA.answer(invoice.replace("INV/1 (a)", "INV/11 (a)"));
		upload(acme, "other-number.jpg").andExpect(jsonPath("$.status").value("COMPLETED"));
		OLLAMA.answer(invoice.replace("Paper Ltd", "Pens Ltd"));
		upload(acme, "other-vendor.jpg").andExpect(jsonPath("$.status").value("COMPLETED"));
		OLLAMA.answer(invoice);
		upload(signIn("admin@globex.test"), "other-company.jpg").andExpect(jsonPath("$.status").value("COMPLETED"));
	}

	@Test
	void onlyTheCompanysAdminDeletesInvoices() throws Exception {
		register("Acme", "admin@acme.test");
		register("Globex", "admin@globex.test");
		String acme = signIn("admin@acme.test");
		add(acme, "uploader@acme.test");
		String uploader = signIn("uploader@acme.test");
		OLLAMA.answer("not json");
		String invoice = "/api/invoices/" + JsonPath
			.read(upload(uploader, "a.jpg").andReturn().getResponse().getContentAsString(), "$.invoiceId");
		upload(uploader, "b.jpg");

		mvc.perform(delete(invoice)).andExpect(status().isUnauthorized());
		mvc.perform(delete(invoice).header("Authorization", uploader)).andExpect(status().isForbidden());
		mvc.perform(delete(invoice).header("Authorization", signIn("admin@globex.test"))).andExpect(status().isNotFound());
		mvc.perform(get(invoice).header("Authorization", acme)).andExpect(status().isOk());

		mvc.perform(delete(invoice).header("Authorization", acme)).andExpect(status().isNoContent());
		mvc.perform(get(invoice).header("Authorization", acme)).andExpect(status().isNotFound());
		mvc.perform(delete(invoice).header("Authorization", acme)).andExpect(status().isNotFound());
		mvc.perform(get("/api/invoices").header("Authorization", acme))
			.andExpect(jsonPath("$.content", hasSize(1)))
			.andExpect(jsonPath("$.content[0].fileName").value("b.jpg"));
	}

	private ResultActions upload(String token, String fileName) throws Exception {
		return mvc.perform(multipart("/api/invoices")
			.file(new MockMultipartFile("file", fileName, null, Files.readAllBytes(Path.of("samples/handwritten.jpg"))))
			.header("Authorization", token));
	}

	@Test
	void storesATransactionOnceHoweverManyStatementsContainIt() throws Exception {
		register("Acme", "admin@acme.test");
		register("Globex", "admin@globex.test");
		String acme = signIn("admin@acme.test");
		byte[] june = new StatementPdf("01-06-2026", "30-06-2026").opening("100.00")
			.row("10-06-2026", null, "10.00", null, "90.00", "TRF/ONE/TRF")
			.row("20-06-2026", "123456", null, "5.00", "95.00", "Clg/TWO/SOME BANK")
			.totals("10.00", "5.00", "95.00")
			.bytes();
		byte[] later = new StatementPdf("15-06-2026", "15-07-2026").opening("90.00")
			.row("20-06-2026", "123456", null, "5.00", "95.00", "Clg/TWO/SOME BANK")
			.row("01-07-2026", null, "15.00", null, "80.00", "TRF/THREE/TRF")
			.totals("15.00", "5.00", "80.00")
			.bytes();
		String first = statementId(uploadStatement(acme, june).andExpect(status().isCreated())
			.andExpect(jsonPath("$.accountEnding").value("1234"))
			.andExpect(jsonPath("$.reviewReasons", hasSize(0)))
			.andExpect(jsonPath("$.newTransactions").value(2)));
		String second = statementId(uploadStatement(acme, later).andExpect(jsonPath("$.transactions").value(2))
			.andExpect(jsonPath("$.newTransactions").value(1)));
		assertThat(mongo.getCollection("bankTransactions").countDocuments()).isEqualTo(3);
		mvc.perform(get(second + "/transactions").header("Authorization", acme))
			.andExpect(jsonPath("$.content[*].party").value(contains("TWO", "THREE")))
			.andExpect(jsonPath("$.content[0].credit").value(5.0))
			.andExpect(jsonPath("$.content[0].date").value("2026-06-20"))
			.andExpect(jsonPath("$.content[0].companyId").doesNotExist());
		// Another company with the same statement has its own transactions.
		uploadStatement(signIn("admin@globex.test"), june).andExpect(jsonPath("$.newTransactions").value(2));

		mvc.perform(delete(first).header("Authorization", acme)).andExpect(status().isNoContent());
		mvc.perform(get(first).header("Authorization", acme)).andExpect(status().isNotFound());
		mvc.perform(get(second + "/transactions").header("Authorization", acme))
			.andExpect(jsonPath("$.content", hasSize(2)));
		assertThat(mongo.getCollection("bankTransactions").countDocuments()).isEqualTo(4);
		assertThat(mongo.getCollection("bankStatements").find().into(new ArrayList<>()).toString())
			.doesNotContain("900000000001234");
	}

	@Test
	void onlyTheCompanysAdminSeesBankStatements() throws Exception {
		register("Acme", "admin@acme.test");
		register("Globex", "admin@globex.test");
		String acme = signIn("admin@acme.test");
		add(acme, "uploader@acme.test");
		byte[] pdf = new StatementPdf("01-06-2026", "30-06-2026").opening("100.00")
			.row("10-06-2026", null, "10.00", null, "90.00", "TRF/ONE/TRF")
			.totals("10.00", "0.00", "90.00")
			.bytes();
		String statement = statementId(uploadStatement(acme, pdf));

		for (String other : new String[] { signIn("uploader@acme.test"),
				AccessTokens.bearer(mvc, "invoices:read invoices:write") }) {
			uploadStatement(other, pdf).andExpect(status().isForbidden());
			mvc.perform(get("/api/statements").header("Authorization", other)).andExpect(status().isForbidden());
			mvc.perform(get(statement).header("Authorization", other)).andExpect(status().isForbidden());
			mvc.perform(delete(statement).header("Authorization", other)).andExpect(status().isForbidden());
		}
		String globex = signIn("admin@globex.test");
		mvc.perform(get("/api/statements").header("Authorization", globex)).andExpect(jsonPath("$.content", hasSize(0)));
		mvc.perform(get(statement).header("Authorization", globex)).andExpect(status().isNotFound());
		mvc.perform(get(statement + "/transactions").header("Authorization", globex)).andExpect(status().isNotFound());
		mvc.perform(delete(statement).header("Authorization", globex)).andExpect(status().isNotFound());
		mvc.perform(get(statement).header("Authorization", acme)).andExpect(status().isOk());

		uploadStatement(acme, Files.readAllBytes(Path.of("samples/digital.pdf")))
			.andExpect(status().isUnprocessableContent())
			.andExpect(jsonPath("$.detail").value(startsWith("This does not look like an Axis Bank statement")));
	}

	@Test
	void anAdminEntersTheNameThatTheBankDidNotPrint() throws Exception {
		register("Acme", "admin@acme.test");
		register("Globex", "admin@globex.test");
		String acme = signIn("admin@acme.test");
		add(acme, "uploader@acme.test");
		byte[] pdf = new StatementPdf("01-06-2026", "30-06-2026").opening("100.00")
			.row("10-06-2026", null, "10.00", null, "90.00", "MOB/SELFFT/123456789012/123456789012")
			.row("11-06-2026", null, "10.00", null, "80.00", "TRF/ONE/TRF")
			.totals("20.00", "0.00", "80.00")
			.bytes();
		String statement = statementId(uploadStatement(acme, pdf));
		String rows = mvc.perform(get(statement + "/transactions").header("Authorization", acme))
			.andExpect(jsonPath("$.content[0].party").isEmpty())
			.andExpect(jsonPath("$.content[0].enteredParty").isEmpty())
			.andReturn()
			.getResponse()
			.getContentAsString();
		String unnamed = statement + "/transactions/" + JsonPath.read(rows, "$.content[0].id") + "/party";
		String named = statement + "/transactions/" + JsonPath.read(rows, "$.content[1].id") + "/party";

		enterParty(unnamed, acme, "  Own account ").andExpect(status().isOk())
			.andExpect(jsonPath("$.party").isEmpty())
			.andExpect(jsonPath("$.enteredParty").value("Own account"));
		enterParty(named, acme, "Other").andExpect(status().isConflict());
		enterParty(statement + "/transactions/unknown/party", acme, "Other").andExpect(status().isNotFound());
		enterParty(unnamed, acme, "x".repeat(201)).andExpect(status().isBadRequest());
		enterParty(unnamed, signIn("admin@globex.test"), "Other").andExpect(status().isNotFound());
		enterParty(unnamed, signIn("uploader@acme.test"), "Other").andExpect(status().isForbidden());

		// The name stays when another statement with the same transaction is uploaded.
		String again = statementId(uploadStatement(acme, pdf).andExpect(jsonPath("$.newTransactions").value(0)));
		mvc.perform(get(again + "/transactions").header("Authorization", acme))
			.andExpect(jsonPath("$.content[0].enteredParty").value("Own account"))
			.andExpect(jsonPath("$.content[1].party").value("ONE"))
			.andExpect(jsonPath("$.content[1].enteredParty").isEmpty());

		enterParty(unnamed, acme, " ").andExpect(status().isOk()).andExpect(jsonPath("$.enteredParty").isEmpty());
	}

	@Test
	void exportsAStatementForTally() throws Exception {
		register("Acme", "admin@acme.test");
		register("Globex", "admin@globex.test");
		String acme = signIn("admin@acme.test");
		String statement = statementId(uploadStatement(acme, new StatementPdf("01-06-2026", "30-06-2026").opening("100.00")
			.row("10-06-2026", null, "10.00", null, "90.00", "TRF/ONE/TRF")
			.row("20-06-2026", null, null, "5.00", "95.00", "TRF/TWO/TRF")
			.totals("10.00", "5.00", "95.00")
			.bytes()));

		mvc.perform(tally(statement, acme, "VOUCHERS", "Axis CA"))
			.andExpect(status().isOk())
			.andExpect(header().string("Content-Disposition", containsString("tally-vouchers-1234-2026-06-01-to-2026-06-30.xml")))
			.andExpect(xpath("count(//VOUCHER)").number(2.0))
			.andExpect(xpath("//VOUCHER[1]/NARRATION").string("TRF/ONE/TRF"));
		mvc.perform(tally(statement, acme, "VOUCHERS", "Axis CA").param("from", "2026-06-20"))
			.andExpect(xpath("count(//VOUCHER)").number(1.0));
		mvc.perform(tally(statement, acme, "LEDGERS", "Axis CA"))
			.andExpect(xpath("//LEDGER[1]/NAME").string("ONE"))
			.andExpect(xpath("count(//LEDGER)").number(2.0));

		mvc.perform(tally(statement, acme, "VOUCHERS", "Axis CA").param("format", "JSON"))
			.andExpect(header().string("Content-Disposition", containsString(".json")))
			.andExpect(jsonPath("$.tallymessage", hasSize(2)));
		mvc.perform(tally(statement, acme, "LEDGERS", "Axis CA").param("format", "XLSX"))
			.andExpect(status().isOk())
			.andExpect(header().string("Content-Disposition", containsString(".xlsx")));

		mvc.perform(tally(statement, acme, "VOUCHERS", "Axis CA").param("to", "2026-06-01"))
			.andExpect(status().isBadRequest());
		mvc.perform(tally(statement, acme, "VOUCHERS", " ")).andExpect(status().isBadRequest());
		mvc.perform(tally(statement, acme, "VOUCHERS", "bank suspense")).andExpect(status().isBadRequest());
		mvc.perform(tally(statement, signIn("admin@globex.test"), "VOUCHERS", "Axis CA"))
			.andExpect(status().isNotFound());
	}

	@Test
	void exportsInvoicesForTally() throws Exception {
		register("Acme", "admin@acme.test");
		register("Globex", "admin@globex.test");
		String acme = signIn("admin@acme.test");
		add(acme, "uploader@acme.test");
		String companyId = mongo.getCollection("companies").find(new Document("name", "Acme")).first()
			.getObjectId("_id").toHexString();
		InvoiceData data = new InvoiceData("Seller", null, "07BBBBB1111B1ZP", "Acme", null, "07AAAAA0000A1Z4", "P-1",
				"1/8/2026", LocalDate.of(2026, 8, 1), null, "INR", List.of(), new BigDecimal("100.00"),
				new BigDecimal("18.00"), new BigDecimal("9.00"), new BigDecimal("9.00"), null, null,
				new BigDecimal("118.00"));
		Invoice good = mongo.save(new Invoice(null, "good.pdf", 1, SourceType.DIGITAL, InvoiceStatus.COMPLETED, List.of(),
				null, "test", data, Instant.now(), companyId, "Admin", List.of()));
		Invoice failed = mongo.save(new Invoice(null, "failed.pdf", 1, null, InvoiceStatus.FAILED, List.of(), "Error",
				"test", null, Instant.now(), companyId, "Admin", List.of()));

		mvc.perform(invoiceTally("/check", acme))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.ready").value(1))
			.andExpect(jsonPath("$.booked.cgst").value(9.0))
			.andExpect(jsonPath("$.booked.total").value(118.0))
			.andExpect(jsonPath("$.leftOut", hasSize(1)))
			.andExpect(jsonPath("$.leftOut[0].id").value(failed.id()));
		mvc.perform(invoiceTally("", acme).param("file", "VOUCHERS"))
			.andExpect(status().isOk())
			.andExpect(header().string("Content-Disposition", containsString("tally-purchases-vouchers-")))
			.andExpect(xpath("//VOUCHER/REFERENCE").string("P-1"))
			.andExpect(xpath("//VOUCHER/PARTYGSTIN").string("07BBBBB1111B1ZP"))
			.andExpect(xpath("count(//LEDGERNAME)").number(4.0));
		mvc.perform(invoiceTally("", acme).param("file", "LEDGERS").param("format", "JSON").param("id", good.id()))
			.andExpect(jsonPath("$.tallymessage[0].parent").value("Sundry Creditors"));

		mvc.perform(invoiceTally("", acme).param("file", "VOUCHERS").param("from", "2026-08-02"))
			.andExpect(status().isBadRequest());
		mvc.perform(get("/api/invoices/tally/check").header("Authorization", acme)
			.param("kind", "SALES")
			.param("gstin", "07AAAAA0000A1ZX")).andExpect(status().isBadRequest());
		mvc.perform(get("/api/invoices/tally/check").header("Authorization", acme)).andExpect(status().isBadRequest());
		mvc.perform(get("/api/invoices/tally").header("Authorization", acme)
			.param("kind", "PURCHASES")
			.param("gstin", "07AAAAA0000A1Z4")
			.param("file", "VOUCHERS")).andExpect(status().isBadRequest());
		mvc.perform(invoiceTally("/check", signIn("admin@globex.test"))).andExpect(jsonPath("$.ready").value(0));
		mvc.perform(invoiceTally("/check", signIn("uploader@acme.test"))).andExpect(status().isForbidden());
	}

	@Test
	void usersEnterWhatAnInvoiceDoesNotShow() throws Exception {
		register("Acme", "admin@acme.test");
		register("Globex", "admin@globex.test");
		String acme = signIn("admin@acme.test");
		add(acme, "uploader@acme.test");
		String uploader = signIn("uploader@acme.test");
		OLLAMA.answer("""
				{"handwritten": false, "vendorName": "Seller", "vendorGstin": "SELLER", "customerName": "Acme",
				 "customerGstin": null, "invoiceNumber": "1", "invoiceDateText": "1 May 2026", "invoiceDate": "2026-05-01",
				 "currency": "INR", "lineItems": [{"description": "Work", "quantity": 1, "rateBeforeTax": 100, "amount": 100}],
				 "subtotal": 100, "cgst": null, "sgst": 0, "igst": null, "tax": 18, "total": 118}"""
			.replace("SELLER", GSTIN_SELLER));
		int before = OLLAMA.requests();
		String invoice = "/api/invoices/" + JsonPath.read(upload(uploader, "a.jpg")
			.andExpect(jsonPath("$.reviewReasons", contains("customerGstin is missing", "cgst, sgst or igst is missing")))
			.andExpect(jsonPath("$.data.sgst").isEmpty())
			.andReturn().getResponse().getContentAsString(), "$.id");
		assertThat(OLLAMA.requests()).isGreaterThan(before);

		enterDetails(invoice, uploader, "{\"cgst\": 9, \"sgst\": 9.00}").andExpect(status().isOk())
			.andExpect(jsonPath("$.data.cgst").value(9))
			.andExpect(jsonPath("$.data.vendorGstin").value(GSTIN_SELLER))
			.andExpect(jsonPath("$.enteredFields", contains("cgst", "sgst")))
			.andExpect(jsonPath("$.reviewReasons", contains("customerGstin is missing")));
		// What was entered can be changed, and blank removes it.
		enterDetails(invoice, acme, "{\"customerGstin\": \" " + GSTIN_ACME.toLowerCase() + " \", \"igst\": 18}")
			.andExpect(jsonPath("$.status").value("COMPLETED"))
			.andExpect(jsonPath("$.data.customerGstin").value(GSTIN_ACME))
			.andExpect(jsonPath("$.data.cgst").isEmpty())
			.andExpect(jsonPath("$.enteredFields", contains("customerGstin", "igst")));
		mvc.perform(get("/api/invoices/tally/gstins").header("Authorization", acme))
			.andExpect(jsonPath("$[*].gstin", containsInAnyOrder(GSTIN_ACME, GSTIN_SELLER)))
			.andExpect(jsonPath("$[0].invoices").value(1));

		// The printed value stays.
		enterDetails(invoice, acme, "{\"vendorGstin\": \"" + GSTIN_ACME + "\"}").andExpect(status().isConflict());
		enterDetails(invoice, acme, "{\"customerGstin\": \"07AAAAA\"}").andExpect(status().isBadRequest());
		enterDetails(invoice, acme, "{\"igst\": -1}").andExpect(status().isBadRequest());
		enterDetails(invoice, acme, "{\"igst\": 1.234}").andExpect(status().isBadRequest());
		enterDetails(invoice, signIn("admin@globex.test"), "{}").andExpect(status().isNotFound());
		mvc.perform(get(invoice).header("Authorization", acme)).andExpect(jsonPath("$.data.igst").value(18));

		OLLAMA.answer("not json");
		String failed = "/api/invoices/" + JsonPath
			.read(upload(acme, "b.jpg").andReturn().getResponse().getContentAsString(), "$.invoiceId");
		enterDetails(failed, acme, "{\"igst\": 1}").andExpect(status().isConflict());
	}

	private ResultActions enterDetails(String invoice, String token, String json) throws Exception {
		return mvc.perform(put(invoice + "/details").header("Authorization", token)
			.contentType(MediaType.APPLICATION_JSON)
			.content(json));
	}

	private static MockHttpServletRequestBuilder invoiceTally(String path, String token) {
		return get("/api/invoices/tally" + path).header("Authorization", token)
			.param("kind", "PURCHASES")
			.param("gstin", "07AAAAA0000A1Z4")
			.param("account", "Purchase")
			.param("cgst", "CGST")
			.param("sgst", "SGST")
			.param("igst", "IGST")
			.param("roundOff", "Round Off");
	}

	private static MockHttpServletRequestBuilder tally(String statement, String token, String file, String bankLedger) {
		return get(statement + "/tally").header("Authorization", token)
			.param("file", file)
			.param("bankLedger", bankLedger)
			.param("suspenseLedger", "Bank Suspense")
			.param("byName", "true");
	}

	private ResultActions enterParty(String path, String token, String name) throws Exception {
		return mvc.perform(put(path).header("Authorization", token)
			.contentType(MediaType.APPLICATION_JSON)
			.content("{\"name\": \"" + name + "\"}"));
	}

	private ResultActions uploadStatement(String token, byte[] pdf) throws Exception {
		return mvc.perform(multipart("/api/statements").file(new MockMultipartFile("file", "statement.pdf", null, pdf))
			.header("Authorization", token));
	}

	private static String statementId(ResultActions upload) throws Exception {
		return "/api/statements/" + JsonPath.read(upload.andReturn().getResponse().getContentAsString(), "$.id");
	}

	@Test
	void anEmailCanOnlyBeUsedOnce() throws Exception {
		register("Acme", "admin@acme.test");
		register("Globex", "ADMIN@acme.test").andExpect(status().isConflict())
			.andExpect(jsonPath("$.detail").value("This email address already has an account"));
		assertThat(mongo.getCollection("companies").countDocuments()).isEqualTo(1);
	}

	@Test
	void rejectsBadRegistrations() throws Exception {
		register("", "admin@acme.test").andExpect(status().isBadRequest());
		register("Acme", "not an email").andExpect(status().isBadRequest());
		mvc.perform(post("/api/registrations").contentType(MediaType.APPLICATION_JSON)
			.content("{\"companyName\":\"A\",\"name\":\"B\",\"email\":\"a@b.test\",\"password\":\"short\"}"))
			.andExpect(status().isBadRequest());
		assertThat(mongo.getCollection("companies").countDocuments()).isZero();
	}

	@Test
	void signInNeedsTheRightPasswordAndACsrfToken() throws Exception {
		register("Acme", "admin@acme.test");
		MockHttpSession session = new MockHttpSession();
		assertThat(redirect(login(session, "admin@acme.test", "wrong"))).endsWith("/login?error");
		assertThat(redirect(post("/login").session(session).param("username", "admin@acme.test").param("password", PASSWORD)))
			.endsWith("/login?expired");
	}

	@Test
	void theWebClientNeedsPkceAndItsOwnRedirectAddress() throws Exception {
		mvc.perform(authorize(new MockHttpSession(), "http://evil.test/callback")).andExpect(status().isBadRequest());
		register("Acme", "admin@acme.test");
		MockHttpSession session = new MockHttpSession();
		mvc.perform(login(session, "admin@acme.test", PASSWORD));
		String location = redirect(get("/oauth2/authorize").session(session)
			.accept(MediaType.TEXT_HTML)
			.queryParam("response_type", "code")
			.queryParam("client_id", "invoice-web")
			.queryParam("scope", "invoices:read")
			.queryParam("redirect_uri", "http://localhost:5173/callback"));
		assertThat(location).contains("error=invalid_request").doesNotContain("code=");
	}

	@Test
	void aDeletedUserGetsNoNewToken() throws Exception {
		register("Acme", "admin@acme.test");
		String admin = signIn("admin@acme.test");
		String id = add(admin, "uploader@acme.test");
		MockHttpSession session = new MockHttpSession();
		mvc.perform(login(session, "uploader@acme.test", PASSWORD));
		mvc.perform(delete("/api/users/" + id).header("Authorization", admin)).andExpect(status().isNoContent());
		mvc.perform(exchange(code(redirect(authorize(session, "http://localhost:5173/callback")))))
			.andExpect(status().isBadRequest());
	}

	private ResultActions register(String company, String email) throws Exception {
		return mvc.perform(post("/api/registrations").contentType(MediaType.APPLICATION_JSON)
			.content("{\"companyName\":\"%s\",\"name\":\"Some Admin\",\"email\":\"%s\",\"password\":\"%s\"}"
				.formatted(company, email, PASSWORD)));
	}

	private static MockHttpServletRequestBuilder newUser(String token, String email) {
		return post("/api/users").header("Authorization", token)
			.contentType(MediaType.APPLICATION_JSON)
			.content("{\"name\":\"Some User\",\"email\":\"%s\",\"password\":\"%s\"}".formatted(email, PASSWORD));
	}

	private String add(String token, String email) throws Exception {
		return JsonPath.read(mvc.perform(newUser(token, email))
			.andExpect(status().isCreated())
			.andExpect(jsonPath("$.role").value("UPLOADER"))
			.andReturn()
			.getResponse()
			.getContentAsString(), "$.id");
	}

	/** Goes from the authorization request through the sign-in form to the token. */
	private String signIn(String email) throws Exception {
		MockHttpSession session = new MockHttpSession();
		assertThat(redirect(authorize(session, "http://localhost:5173/callback"))).endsWith("/login");
		assertThat(redirect(login(session, email, PASSWORD))).contains("/oauth2/authorize");
		String body = mvc.perform(exchange(code(redirect(authorize(session, "http://localhost:5173/callback")))))
			.andExpect(status().isOk())
			.andReturn()
			.getResponse()
			.getContentAsString();
		return "Bearer " + JsonPath.read(body, "$.access_token");
	}

	private MockHttpServletRequestBuilder login(MockHttpSession session, String email, String password) throws Exception {
		String csrf = mvc.perform(get("/login/csrf").session(session)).andReturn().getResponse().getContentAsString();
		return post("/login").session(session)
			.param(JsonPath.read(csrf, "$.parameterName"), JsonPath.<String>read(csrf, "$.token"))
			.param("username", email)
			.param("password", password);
	}

	private static MockHttpServletRequestBuilder authorize(MockHttpSession session, String redirectUri) throws Exception {
		byte[] hash = MessageDigest.getInstance("SHA-256").digest(VERIFIER.getBytes(StandardCharsets.US_ASCII));
		return get("/oauth2/authorize").session(session)
			.accept(MediaType.TEXT_HTML)
			.queryParam("response_type", "code")
			.queryParam("client_id", "invoice-web")
			.queryParam("scope", "invoices:read invoices:write users:manage")
			.queryParam("redirect_uri", redirectUri)
			.queryParam("state", "test-state")
			.queryParam("code_challenge", Base64.getUrlEncoder().withoutPadding().encodeToString(hash))
			.queryParam("code_challenge_method", "S256");
	}

	private static MockHttpServletRequestBuilder exchange(String code) {
		return post("/oauth2/token").param("grant_type", "authorization_code")
			.param("client_id", "invoice-web")
			.param("redirect_uri", "http://localhost:5173/callback")
			.param("code", code)
			.param("code_verifier", VERIFIER);
	}

	private String redirect(MockHttpServletRequestBuilder request) throws Exception {
		return mvc.perform(request).andExpect(status().is3xxRedirection()).andReturn().getResponse().getHeader("Location");
	}

	private static String code(String location) {
		return UriComponentsBuilder.fromUriString(location).build().getQueryParams().getFirst("code");
	}

}
