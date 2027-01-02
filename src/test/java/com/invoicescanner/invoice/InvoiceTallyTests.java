package com.invoicescanner.invoice;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

import com.invoicescanner.tally.TallyFormat;
import com.invoicescanner.tally.TallyLedger;
import com.invoicescanner.tally.TallyVoucher;
import org.dhatim.fastexcel.reader.Cell;
import org.dhatim.fastexcel.reader.ReadableWorkbook;
import org.dhatim.fastexcel.reader.Row;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class InvoiceTallyTests {

	private static final String OWN = "07AAAAA0000A1Z4";

	private static final String DELHI = "07BBBBB1111B1ZP";

	private static final String HARYANA = "06CCCCC2222C1ZC";

	private static final InvoiceTally.Ledgers LEDGERS = new InvoiceTally.Ledgers("Goods", "CGST", "SGST", "IGST",
			"Round Off");

	private final List<Invoice> invoices = new ArrayList<>();

	@Test
	void booksAPurchaseFromTheSameState() {
		add("Seller", DELHI, "Us", OWN, "1", "100.00", split("9.02", "9.03"), "-0.05", "118.00");
		TallyVoucher voucher = purchases().vouchers(LEDGERS).getFirst();
		assertThat(voucher.type()).isEqualTo("Purchase");
		// Tally numbers the purchase itself; the seller's number is the reference.
		assertThat(voucher.number()).isNull();
		assertThat(voucher.reference()).isEqualTo("1");
		assertThat(voucher.partyGstin()).isEqualTo(DELHI);
		assertThat(lines(voucher)).containsExactly("Seller Cr 118.00", "Goods Dr 100.00", "CGST Dr 9.02",
				"SGST Dr 9.03", "Round Off Cr 0.05");
		assertBalanced(voucher);
		assertThat(purchases().ledgers()).containsExactly(new TallyLedger("Seller", "Sundry Creditors"));
	}

	@Test
	void booksASaleToAnotherState() {
		add("Us", OWN, "Customer", HARYANA, "S-7", "100.00", igst("18.40"), "0.60", "119.00");
		InvoiceTally sales = tally(InvoiceTally.Kind.SALES, false);
		TallyVoucher voucher = sales.vouchers(LEDGERS).getFirst();
		assertThat(voucher.type()).isEqualTo("Sales");
		assertThat(voucher.number()).isEqualTo("S-7");
		assertThat(lines(voucher)).containsExactly("Customer Dr 119.00", "Goods Cr 100.00", "IGST Cr 18.40",
				"Round Off Cr 0.60");
		assertBalanced(voucher);
		assertThat(sales.ledgers()).containsExactly(new TallyLedger("Customer", "Sundry Debtors"));
		// The same invoice is no purchase.
		assertThat(purchases().count()).isZero();
		assertThat(purchases().otherKind()).isEqualTo(1);
		assertThat(purchases().leftOut()).isEmpty();
	}

	@Test
	void booksACashSaleToTallysOwnCashLedger() {
		add("Us", OWN, "CASH", null, "1", "100.00", split("9.00", "9.00"), null, "118.00");
		InvoiceTally sales = tally(InvoiceTally.Kind.SALES, false);
		assertThat(lines(sales.vouchers(LEDGERS).getFirst())).containsExactly("Cash Dr 118.00", "Goods Cr 100.00",
				"CGST Cr 9.00", "SGST Cr 9.00");
		assertThat(sales.ledgers()).isEmpty();
	}

	@Test
	void booksAnInvoiceWithoutTaxAndAnUnprintedPaisa() {
		add("Seller", null, "Us", OWN, "1", "100.00", NO_TAX, null, "100.00");
		add("Seller", DELHI, "Us", OWN, "2", "100.00", split("9.00", "9.00"), null, "118.01");
		List<TallyVoucher> vouchers = purchases().vouchers(LEDGERS);
		assertThat(lines(vouchers.get(0))).containsExactly("Seller Cr 100.00", "Goods Dr 100.00");
		assertThat(lines(vouchers.get(1))).endsWith("Round Off Dr 0.01");
		vouchers.forEach(InvoiceTallyTests::assertBalanced);
	}

	@Test
	void leavesOutWhatIsNotCertain() {
		add("Seller", DELHI, "Someone", HARYANA, "1", "100.00", split("9.00", "9.00"), null, "118.00");
		add("Seller", DELHI, "Us", OWN, "2", "100.00", new Tax(decimal("18.00"), null, null, null), null, "118.00");
		add("Seller", DELHI, "Us", OWN, "2b", "100.00", new Tax(decimal("18.00"), null, null, decimal("15.00")), null,
				"118.00");
		add("Seller", DELHI, "Us", null, "2c", "100.00", split("9.00", "9.00"), null, "118.00");
		add("Seller", DELHI, "Us", OWN, "3", "100.00", split("9.00", "9.00"), null, "120.00");
		add("Seller", DELHI, "Us", OWN, "4", "100.00", NO_TAX, null, "118.00");
		add("Seller", DELHI, "Us", OWN, null, "100.00", split("9.00", "9.00"), null, "118.00");
		add("Seller", DELHI, "Us", OWN, "6", "-100.00", igst("-18.00"), null, "-118.00");
		assertThat(purchases().count()).isZero();
		assertThat(purchases().leftOut()).extracting(InvoiceTally.LeftOut::reason)
			.satisfiesExactly(reason -> assertThat(reason).startsWith("Your GSTIN is not on it"),
					reason -> assertThat(reason).startsWith("CGST, SGST or IGST is missing"),
					reason -> assertThat(reason).contains("do not add up to the tax"),
					reason -> assertThat(reason).startsWith("The GSTIN of the buyer is missing"),
					reason -> assertThat(reason).contains("do not add up to the total"),
					reason -> assertThat(reason).contains("tax is missing"),
					reason -> assertThat(reason).contains("number is missing"),
					reason -> assertThat(reason).contains("zero or negative"));
	}

	@Test
	void exportsInvoicesThatNeedReviewOnlyWhenAsked() {
		add("Seller", DELHI, "Us", OWN, "1", "100.00", split("9.00", "9.00"), null, "118.00");
		Invoice invoice = invoices.getFirst();
		invoices.set(0, new Invoice("id", null, 1, null, InvoiceStatus.NEEDS_REVIEW, List.of("x"), null, null,
				invoice.data(), Instant.EPOCH, null, null, null));
		assertThat(purchases().leftOut().getFirst().reason()).isEqualTo("It needs review");
		assertThat(tally(InvoiceTally.Kind.PURCHASES, true).count()).isEqualTo(1);
		assertThat(new InvoiceTally(
				new InvoiceTallyRequest(InvoiceTally.Kind.PURCHASES, OWN, "id", null, null, null), invoices)
			.count()).isEqualTo(1);
	}

	@Test
	void exportsAnInvoiceThatWasUploadedTwiceOnce() {
		add("Seller", DELHI, "Us", OWN, "A 1", "100.00", split("9.00", "9.00"), null, "118.00");
		add("SELLER", DELHI, "Us", OWN, "a1", "100.00", split("9.00", "9.00"), null, "118.00");
		add("Other", HARYANA, "Us", OWN, "A 1", "100.00", split("9.00", "9.00"), null, "118.00");
		assertThat(purchases().count()).isEqualTo(2);
		assertThat(purchases().leftOut().getFirst().reason()).contains("more than once");
	}

	@Test
	void givesAPartyOneLedger() {
		add("Seller & Co.", DELHI, "Us", OWN, "1", "100.00", split("9.00", "9.00"), null, "118.00");
		add("SELLER & CO", DELHI, "Us", OWN, "2", "100.00", split("9.00", "9.00"), null, "118.00");
		add("Seller and Company", DELHI, "Us", OWN, "3", "100.00", split("9.00", "9.00"), null, "118.00");
		assertThat(purchases().ledgers()).extracting(TallyLedger::name).containsExactly("Seller & Co.");
		assertThat(purchases().vouchers(LEDGERS)).extracting(TallyVoucher::party).containsOnly("Seller & Co.");
	}

	@Test
	void writesTheNumbersToExcel() throws Exception {
		add("Us", OWN, "Customer", DELHI, "0042", "100.00", split("9.00", "9.00"), null, "118.00");
		byte[] file = TallyFormat.XLSX.vouchers(tally(InvoiceTally.Kind.SALES, false).vouchers(LEDGERS));
		try (ReadableWorkbook workbook = new ReadableWorkbook(new java.io.ByteArrayInputStream(file))) {
			List<Row> rows = workbook.getFirstSheet().read();
			assertThat(rows).hasSize(5);
			assertThat(rows.get(0).stream().map(Cell::getText)).containsExactly("Voucher Date", "Voucher Type Name",
					"Voucher Number", "Ledger Name", "Ledger Amount ", "Ledger Amount Dr/Cr", "Reference No.",
					"Reference Date", "Voucher Narration");
			assertThat(rows.get(1).getCellText(2)).isEqualTo("0042");
			assertThat(rows.get(1).getCellText(6)).isEqualTo("0042");
			assertThat(rows.get(1).getCellAsDate(7).orElseThrow().toLocalDate()).isEqualTo(LocalDate.of(2026, 8, 1));
		}
	}

	@Test
	void booksTheTaxAsPrintedWhateverTheStates() {
		// Delivered to another state than the buyer's, and a seller without a GSTIN.
		add("Seller", DELHI, "Us", OWN, "1", "100.00", igst("18.00"), null, "118.00");
		add("Seller", null, "Us", OWN, "2", "100.00", new Tax(null, decimal("9.00"), decimal("9.00"), null), null,
				"118.00");
		List<TallyVoucher> vouchers = purchases().vouchers(LEDGERS);
		assertThat(lines(vouchers.get(0))).contains("IGST Dr 18.00");
		assertThat(lines(vouchers.get(1))).contains("CGST Dr 9.00", "SGST Dr 9.00");
		vouchers.forEach(InvoiceTallyTests::assertBalanced);
	}

	@Test
	void oneInvoiceNeedsNoPrintedGstinOfTheCompany() {
		add("Seller", DELHI, "Us", null, "1", "100.00", igst("18.00"), null, "118.00");
		assertThat(new InvoiceTally(
				new InvoiceTallyRequest(InvoiceTally.Kind.PURCHASES, OWN, "id0", null, null, null), invoices)
			.count()).isEqualTo(1);
	}

	private record Tax(BigDecimal total, BigDecimal cgst, BigDecimal sgst, BigDecimal igst) {
	}

	private static final Tax NO_TAX = new Tax(null, null, null, null);

	private static Tax split(String cgst, String sgst) {
		return new Tax(decimal(cgst).add(decimal(sgst)), decimal(cgst), decimal(sgst), null);
	}

	private static Tax igst(String amount) {
		return new Tax(decimal(amount), null, null, decimal(amount));
	}

	private InvoiceTally purchases() {
		return tally(InvoiceTally.Kind.PURCHASES, false);
	}

	private InvoiceTally tally(InvoiceTally.Kind kind, boolean includeReview) {
		return new InvoiceTally(new InvoiceTallyRequest(kind, OWN, null, null, null, includeReview), invoices);
	}

	private void add(String vendor, String vendorGstin, String customer, String customerGstin, String number,
			String subtotal, Tax tax, String roundOff, String total) {
		InvoiceData data = new InvoiceData(vendor, null, vendorGstin, customer, null, customerGstin, number, null,
				LocalDate.of(2026, 8, 1), null, "INR", List.of(), decimal(subtotal), tax.total(), tax.cgst(),
				tax.sgst(), tax.igst(), decimal(roundOff), decimal(total));
		invoices.add(new Invoice("id" + invoices.size(), null, 1, null, InvoiceStatus.COMPLETED, List.of(), null, null,
				data, Instant.EPOCH, null, null, null));
	}

	private static BigDecimal decimal(String value) {
		return value == null ? null : new BigDecimal(value);
	}

	private static List<String> lines(TallyVoucher voucher) {
		return voucher.lines()
			.stream()
			.map(line -> line.ledger() + (line.debit() ? " Dr " : " Cr ") + line.amount())
			.toList();
	}

	private static void assertBalanced(TallyVoucher voucher) {
		assertThat(voucher.lines()
			.stream()
			.map(line -> line.debit() ? line.amount() : line.amount().negate())
			.reduce(BigDecimal.ZERO, BigDecimal::add)).isEqualByComparingTo("0");
	}

}
