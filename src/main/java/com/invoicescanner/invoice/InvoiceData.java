package com.invoicescanner.invoice;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Objects;
import java.util.stream.Stream;

/**
 * The values read from an invoice. A null value was absent or unreadable. The vendor issued the
 * invoice; the customer is the "billed to" party. {@code subtotal} is the taxable amount.
 * {@code tax} is the whole tax, and {@code cgst}, {@code sgst} and {@code igst} are its parts.
 */
public record InvoiceData(String vendorName, String vendorAddress, String vendorGstin, String customerName,
		String customerAddress, String customerGstin, String invoiceNumber, String invoiceDateText, LocalDate invoiceDate,
		LocalDate dueDate, String currency, List<LineItem> lineItems, BigDecimal subtotal, BigDecimal tax,
		BigDecimal cgst, BigDecimal sgst, BigDecimal igst, BigDecimal roundOff, BigDecimal total) {

	/** True if the invoice says which GST it has. */
	boolean hasGst() {
		return cgst != null || sgst != null || igst != null;
	}

	/** The sum of CGST, SGST and IGST. */
	BigDecimal gst() {
		return Stream.of(cgst, sgst, igst).filter(Objects::nonNull).reduce(BigDecimal.ZERO, BigDecimal::add);
	}

	/** The printed total of the tax, or else the sum of its parts. Null if neither is known. */
	BigDecimal totalTax() {
		return tax != null || !hasGst() ? tax : gst();
	}

}
