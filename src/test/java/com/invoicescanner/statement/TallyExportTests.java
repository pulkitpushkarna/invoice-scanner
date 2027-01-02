package com.invoicescanner.statement;

import java.io.ByteArrayInputStream;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.List;
import java.util.stream.IntStream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import javax.xml.parsers.DocumentBuilderFactory;

import com.invoicescanner.tally.TallyFormat;
import org.dhatim.fastexcel.reader.Cell;
import org.dhatim.fastexcel.reader.ReadableWorkbook;
import org.dhatim.fastexcel.reader.Row;
import org.junit.jupiter.api.Test;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import static org.assertj.core.api.Assertions.assertThat;

class TallyExportTests {

	private static final JsonMapper MAPPER = new JsonMapper();

	private static final BankTransaction OUT = transaction("KrishnaTradingCo", null, "5000.5", null, "123");

	private static final BankTransaction IN = transaction("KRISHNA TRADING CO.", null, null, "70", null);

	private static final BankTransaction UNNAMED = transaction(null, null, "1", null, null);

	private static final BankTransaction ENTERED = transaction(null, "Smith & Sons <Delhi>", "2", null, null);

	private static final List<BankTransaction> ALL = List.of(OUT, IN, UNNAMED, ENTERED);

	@Test
	void writesPaymentsAndReceiptsThatAddUpToZero() throws Exception {
		Document xml = parse(export(true).vouchers(List.of(OUT, IN), TallyFormat.XML));
		assertThat(texts(xml, "REPORTNAME")).containsExactly("Vouchers");
		assertThat(texts(xml, "VOUCHERTYPENAME")).containsExactly("Payment", "Receipt");
		assertThat(texts(xml, "DATE")).containsExactly("20260601", "20260601");
		assertThat(texts(xml, "NARRATION")).containsExactly("IMPS/1 & 2 (cheque no. 123)", "IMPS/1 & 2");
		assertThat(texts(xml, "LEDGERNAME")).containsExactly("KRISHNA TRADING CO.", "Axis CA", "KRISHNA TRADING CO.",
				"Axis CA");
		// The party is debited for a payment, and the bank for a receipt.
		assertThat(texts(xml, "ISDEEMEDPOSITIVE")).containsExactly("Yes", "No", "No", "Yes");
		assertThat(texts(xml, "AMOUNT")).containsExactly("-5000.50", "5000.50", "70.00", "-70.00");
	}

	@Test
	void createsOneLedgerForEachName() throws Exception {
		Document xml = parse(export(true).ledgers(ALL, TallyFormat.XML));
		assertThat(texts(xml, "NAME")).containsExactly("Bank Suspense", "KRISHNA TRADING CO.", "Smith & Sons <Delhi>");
		assertThat(texts(xml, "PARENT")).containsOnly("Suspense A/c");
		assertThat(((Element) xml.getElementsByTagName("LEDGER").item(2)).getAttribute("NAME"))
			.isEqualTo("Smith & Sons <Delhi>");
	}

	@Test
	void spellsANameTheSameWhicheverPartIsExported() throws Exception {
		assertThat(texts(parse(export(true).ledgers(List.of(OUT), TallyFormat.XML)), "NAME")).containsExactly("KRISHNA TRADING CO.");
	}

	@Test
	void canPutEverythingInTheSuspenseLedger() throws Exception {
		assertThat(texts(parse(export(false).ledgers(ALL, TallyFormat.XML)), "NAME")).containsExactly("Bank Suspense");
		assertThat(texts(parse(export(false).vouchers(List.of(OUT), TallyFormat.XML)), "LEDGERNAME")).containsExactly("Bank Suspense",
				"Axis CA");
	}

	@Test
	void neverBooksTheBankAgainstItself() throws Exception {
		BankTransaction own = transaction("AXIS CA", null, "9", null, null);
		TallyExport export = new TallyExport("Axis CA", "Bank Suspense", true, List.of(own));
		assertThat(texts(parse(export.vouchers(List.of(own), TallyFormat.XML)), "LEDGERNAME")).containsExactly("Bank Suspense",
				"Axis CA");
	}

	@Test
	void writesTheSameEntriesAsJson() {
		JsonNode json = MAPPER.readTree(export(true).vouchers(List.of(OUT, IN), TallyFormat.JSON));
		assertThat(json.at("/static_variables/0/name").asString()).isEqualTo("svVchImportFormat");
		JsonNode payment = json.at("/tallymessage/0");
		assertThat(payment.at("/metadata/vchtype").asString()).isEqualTo("Payment");
		assertThat(payment.at("/date").asString()).isEqualTo("20260601");
		assertThat(payment.at("/narration").asString()).isEqualTo("IMPS/1 & 2 (cheque no. 123)");
		assertThat(payment.at("/allledgerentries/0/ledgername").asString()).isEqualTo("KRISHNA TRADING CO.");
		assertThat(payment.at("/allledgerentries/0/isdeemedpositive").asBoolean()).isTrue();
		assertThat(payment.at("/allledgerentries/0/amount").asString()).isEqualTo("-5000.50");
		assertThat(payment.at("/allledgerentries/1/amount").asString()).isEqualTo("5000.50");

		JsonNode ledgers = MAPPER.readTree(export(true).ledgers(ALL, TallyFormat.JSON));
		assertThat(ledgers.at("/tallymessage")).hasSize(3);
		assertThat(ledgers.at("/tallymessage/2/name").asString()).isEqualTo("Smith & Sons <Delhi>");
		assertThat(ledgers.at("/tallymessage/2/parent").asString()).isEqualTo("Suspense A/c");
	}

	@Test
	void writesTheSameEntriesAsExcelWithTallysColumns() throws Exception {
		try (ReadableWorkbook workbook = new ReadableWorkbook(
				new ByteArrayInputStream(export(true).vouchers(List.of(OUT, IN), TallyFormat.XLSX)))) {
			assertThat(workbook.getFirstSheet().getName()).isEqualTo("Accounting Voucher");
			List<Row> rows = workbook.getFirstSheet().read();
			assertThat(rows).hasSize(5);
			// Exactly as in Tally's sample, and without a column for the numbers, as there are none.
			assertThat(rows.get(0).stream().map(Cell::getText)).containsExactly("Voucher Date", "Voucher Type Name",
					"Ledger Name", "Ledger Amount ", "Ledger Amount Dr/Cr", "Voucher Narration");
			assertThat(rows.get(1).getCellAsDate(0).orElseThrow().toLocalDate()).isEqualTo(LocalDate.of(2026, 6, 1));
			assertThat(rows.get(1).getCellText(1)).isEqualTo("Payment");
			assertThat(rows.get(1).getCellText(2)).isEqualTo("KRISHNA TRADING CO.");
			assertThat(rows.get(1).getCellAsNumber(3).orElseThrow()).isEqualByComparingTo("5000.50");
			assertThat(rows.get(1).getCellText(4)).isEqualTo("Dr");
			// Only the first row of a voucher has its date and type.
			assertThat(rows.get(2).getCellText(0)).isEmpty();
			assertThat(rows.get(2).getCellText(1)).isEmpty();
			assertThat(rows.get(2).getCellText(2)).isEqualTo("Axis CA");
			assertThat(rows.get(2).getCellText(4)).isEqualTo("Cr");
			assertThat(rows.get(3).getCellText(4)).isEqualTo("Cr");
			assertThat(rows.get(4).getCellText(4)).isEqualTo("Dr");
		}
		try (ReadableWorkbook workbook = new ReadableWorkbook(
				new ByteArrayInputStream(export(true).ledgers(ALL, TallyFormat.XLSX)))) {
			assertThat(workbook.getFirstSheet().getName()).isEqualTo("Ledger");
			List<Row> rows = workbook.getFirstSheet().read();
			assertThat(rows.get(0).stream().map(Cell::getText)).containsExactly("Name", "Group Name");
			assertThat(rows.get(3).stream().map(Cell::getText)).containsExactly("Smith & Sons <Delhi>", "Suspense A/c");
		}
	}

	@Test
	void theExcelFileStatesItsRealSize() throws Exception {
		// A reader that trusts the stated size would otherwise find an empty sheet.
		byte[] file = export(true).vouchers(List.of(OUT, IN), TallyFormat.XLSX);
		try (ZipInputStream zip = new ZipInputStream(new ByteArrayInputStream(file))) {
			ZipEntry entry = zip.getNextEntry();
			while (!entry.getName().equals("xl/worksheets/sheet1.xml")) {
				entry = zip.getNextEntry();
			}
			assertThat(new String(zip.readAllBytes(), StandardCharsets.UTF_8)).contains("<dimension ref=\"A1:F5\"/>");
		}
	}

	private static TallyExport export(boolean byName) {
		return new TallyExport("Axis CA", "Bank Suspense", byName, ALL);
	}

	private static BankTransaction transaction(String party, String entered, String debit, String credit,
			String cheque) {
		return new BankTransaction("id", "company", List.of(), LocalDate.of(2026, 6, 1), 1, cheque, "IMPS/1 & 2",
				TransactionType.IMPS, null, party, entered, debit == null ? null : new BigDecimal(debit),
				credit == null ? null : new BigDecimal(credit), BigDecimal.ONE);
	}

	private static Document parse(byte[] xml) throws Exception {
		return DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(new ByteArrayInputStream(xml));
	}

	private static List<String> texts(Document xml, String tag) {
		var nodes = xml.getElementsByTagName(tag);
		return IntStream.range(0, nodes.getLength()).mapToObj(i -> nodes.item(i).getTextContent()).toList();
	}

}
