package com.invoicescanner.invoice;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;

class InvoiceReviewerTests {

	private static final LocalDate DATE = LocalDate.of(2026, 3, 14);

	private static final List<LineItem> ITEMS = List.of(item("Paper", "2", "10.00", "20.00"),
			item("Pens", "3", "1.50", "4.50"));

	private final InvoiceReviewer reviewer = new InvoiceReviewer();

	@Test
	void acceptsACompleteInvoiceThatAddsUp() {
		assertThat(reviewer.review(invoice("14 March 2026", ITEMS, "24.50", "4.90", "29.40"))).isEmpty();
	}

	@Test
	void reportsEveryMissingField() {
		var empty = new InvoiceData(null, null, null, null, null, null, null, null, null, null, null, List.of(),
				null, null, null, null, null, null, null);
		assertThat(reviewer.review(empty)).containsExactly("vendorName is missing", "customerName is missing", "invoiceNumber is missing",
				"invoiceDate is missing", "currency is missing", "subtotal is missing", "total is missing",
				"tax is missing", "lineItems is missing");
	}

	@Test
	void allowsMissingTaxOnlyWhenSubtotalIsTheTotal() {
		assertThat(reviewer.review(invoice(null, ITEMS, "24.50", null, "24.50"))).isEmpty();
		assertThat(reviewer.review(invoice(null, ITEMS, "24.50", null, "29.40"))).containsExactly("tax is missing");
	}

	@Test
	void reportsAmountsThatDoNotAddUp() {
		assertThat(reviewer.review(invoice(null, ITEMS, "24.50", "4.90", "92.40")))
			.containsExactly("subtotal + tax + round-off does not equal total");
		assertThat(reviewer.review(invoice(null, ITEMS, "25.40", "4.00", "29.40")))
			.containsExactly("line items do not add up to subtotal");
		assertThat(reviewer.review(invoice(null, List.of(item("Paper", "2", "10.00", "24.50")), "24.50", "0", "24.50")))
			.containsExactly("line item 1: quantity x unit price less discount does not equal amount");
	}

	@Test
	void allowsRoundingDifferences() {
		var items = List.of(item("Hours", "0.333", "10.00", "3.33"));
		assertThat(reviewer.review(invoice(null, items, "3.33", "0.67", "4.01"))).isEmpty();
	}

	@Test
	void reportsIncompleteLineItems() {
		var items = List.of(item("Paper", "2", "10.00", null));
		assertThat(reviewer.review(invoice(null, items, "20.00", "0", "20.00")))
			.containsExactly("line item 1 has missing values");
	}

	@Test
	void worksOutTaxableAmountsWhenPrintedAmountsIncludeTax() {
		var items = List.of(new LineItem("Switch", decimal("800"), decimal("16"), decimal("0"), decimal("15104"), null),
				new LineItem("Socket", decimal("10"), decimal("50"), decimal("10"), decimal("531"), null));
		var invoice = invoice("INR", "27AAPFU0939F1ZV", "12-09-2026", items, "13250.00", "2385.00", "0.40", "15635.40");
		assertThat(invoice.lineItems()).extracting(LineItem::taxableAmount)
			.containsExactly(decimal("12800.00"), decimal("450.00"));
		assertThat(reviewer.review(invoice)).isEmpty();
	}

	@Test
	void doesNotTrustASubtotalThatIncludesTax() {
		var items = List.of(new LineItem("Switch", decimal("800"), decimal("16"), null, decimal("15104"), null));
		var invoice = invoice("INR", null, null, items, "15104", "2304", null, "15104");
		assertThat(invoice.lineItems().getFirst().taxableAmount()).isNull();
		assertThat(reviewer.review(invoice)).contains("subtotal + tax + round-off does not equal total");
	}

	@Test
	void acceptsAFreightLineWithoutQuantity() {
		var items = List.of(item("Bar", "2", "10.00", "20.00"), item("FREIGHT CHARGES", null, null, "5.00"));
		assertThat(reviewer.review(invoice(null, items, "25.00", "0", "25.00"))).isEmpty();
		var unreadable = List.of(item("Bar", "2", "10.00", "20.00"), item("Pens", null, null, "5.00"));
		assertThat(reviewer.review(invoice(null, unreadable, "25.00", "0", "25.00")))
			.containsExactly("line item 2 has missing values");
	}

	@Test
	void ignoresADiscountAlreadyInThePrice() {
		var items = List.of(new LineItem("Shelf", decimal("10"), decimal("90"), decimal("10"), decimal("900"), null));
		assertThat(reviewer.review(invoice(null, items, "900", "0", "900"))).isEmpty();
	}

	@Test
	void requiresAGstinOnIndianInvoicesExceptCashSales() {
		var invoice = invoice("INR", null, null, ITEMS, "24.50", "4.90", null, "29.40");
		assertThat(reviewer.review(invoice)).containsExactly("customerGstin is missing");
	}

	@Test
	void reportsAMisreadGstin() {
		var invoice = invoice("INR", "27AAPFU0939F1ZW", null, ITEMS, "24.50", "4.90", null, "29.40");
		assertThat(reviewer.review(invoice)).singleElement().asString().startsWith("customerGstin is not a valid");
	}

	@ParameterizedTest
	@CsvSource({ "03/04/2026,true", "3-4-26,true", "14/03/2026,false", "03/03/2026,false", "03.04.2026,false",
			"2026-03-04,false", "3 April 2026,false" })
	void reportsDatesThatCouldBeDayOrMonthFirst(String written, boolean ambiguous) {
		assertThat(reviewer.review(invoice(written, ITEMS, "24.50", "4.90", "29.40"))).hasSize(ambiguous ? 1 : 0);
	}

	@Test
	void comparesThePartsOfTheTax() {
		assertThat(reviewer.review(gst("18.00", "9.00", "9.00", null))).isEmpty();
		assertThat(reviewer.review(gst("18.00", null, null, "18.00"))).isEmpty();
		// Only the parts are printed.
		assertThat(reviewer.review(gst(null, "9.00", "9.00", null))).isEmpty();
		assertThat(reviewer.review(gst("18.00", null, null, "15.00")))
			.containsExactly("cgst + sgst + igst does not equal tax");
		assertThat(reviewer.review(gst("18.00", "10.00", "8.00", null))).containsExactly("cgst and sgst are not equal");
		assertThat(reviewer.reviewGst(gst("18.00", null, null, null))).containsExactly("cgst, sgst or igst is missing");
		assertThat(reviewer.reviewGst(gst("18.00", null, null, "18.00"))).isEmpty();
		assertThat(reviewer.reviewGst(gst("0.00", null, null, null))).isEmpty();
	}

	private static InvoiceData gst(String tax, String cgst, String sgst, String igst) {
		return new InvoiceData("Vendor", null, null, "Cash", null, null, "1", "1 May 2026", DATE, null, "INR",
				TaxableAmounts.fill(List.of(item("Work", "1", "100.00", "100.00")), decimal("100.00"), null, null, null),
				decimal("100.00"), decimal(tax), decimal(cgst), decimal(sgst), decimal(igst), null, decimal("118.00"));
	}

	private static InvoiceData invoice(String dateText, List<LineItem> items, String subtotal, String tax,
			String total) {
		return invoice("EUR", null, dateText, items, subtotal, tax, null, total);
	}

	private static InvoiceData invoice(String currency, String gstin, String dateText, List<LineItem> items,
			String subtotal, String tax, String roundOff, String total) {
		return new InvoiceData("Vendor", null, null, "Customer", null, gstin, "1", dateText, DATE, null, currency,
				
				TaxableAmounts.fill(items, decimal(subtotal), decimal(tax), decimal(roundOff), decimal(total)), decimal(subtotal), decimal(tax), null, null, null, decimal(roundOff),
				decimal(total));
	}

	private static LineItem item(String description, String quantity, String unitPrice, String amount) {
		return new LineItem(description, decimal(quantity), decimal(unitPrice), null, decimal(amount), null);
	}

	private static BigDecimal decimal(String value) {
		return value == null ? null : new BigDecimal(value);
	}

}
