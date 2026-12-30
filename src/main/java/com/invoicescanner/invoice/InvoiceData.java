package com.invoicescanner.invoice;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * The values read from an invoice. A null value was absent or unreadable. The vendor issued the
 * invoice; the customer is the "billed to" party. {@code subtotal} is the taxable amount.
 */
public record InvoiceData(String vendorName, String vendorAddress, String vendorGstin, String customerName,
		String customerAddress, String customerGstin, String invoiceNumber, String invoiceDateText, LocalDate invoiceDate,
		LocalDate dueDate, String currency, List<LineItem> lineItems, BigDecimal subtotal, BigDecimal tax,
		BigDecimal roundOff, BigDecimal total) {
}
