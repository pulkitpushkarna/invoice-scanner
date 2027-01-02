package com.invoicescanner.invoice;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

/** What a person can enter when the invoice does not show it. Null leaves a value blank. */
record InvoiceDetails(@Size(max = 20) String vendorGstin, @Size(max = 20) String customerGstin,
		@PositiveOrZero @Digits(integer = 15, fraction = 2) BigDecimal cgst,
		@PositiveOrZero @Digits(integer = 15, fraction = 2) BigDecimal sgst,
		@PositiveOrZero @Digits(integer = 15, fraction = 2) BigDecimal igst) {

	InvoiceDetails {
		vendorGstin = gstin(vendorGstin);
		customerGstin = gstin(customerGstin);
		cgst = amount(cgst);
		sgst = amount(sgst);
		igst = amount(igst);
	}

	static final class ReadFromInvoiceException extends RuntimeException {

		ReadFromInvoiceException(String field) {
			super(field + " was read from the invoice, so it cannot be changed");
		}

	}

	boolean hasInvalidGstin() {
		return (vendorGstin != null && !Gstin.isValid(vendorGstin))
				|| (customerGstin != null && !Gstin.isValid(customerGstin));
	}

	/**
	 * Returns the data with these values, and adds the names of the entered ones to {@code entered}.
	 * @param before the names of the values that were entered earlier, and may change
	 */
	InvoiceData addTo(InvoiceData data, List<String> before, List<String> entered) {
		return new InvoiceData(data.vendorName(), data.vendorAddress(),
				choose("vendorGstin", data.vendorGstin(), vendorGstin, before, entered), data.customerName(),
				data.customerAddress(), choose("customerGstin", data.customerGstin(), customerGstin, before, entered),
				data.invoiceNumber(), data.invoiceDateText(), data.invoiceDate(), data.dueDate(), data.currency(),
				data.lineItems(), data.subtotal(), data.tax(), choose("cgst", data.cgst(), cgst, before, entered),
				choose("sgst", data.sgst(), sgst, before, entered), choose("igst", data.igst(), igst, before, entered),
				data.roundOff(), data.total());
	}

	private static <T extends Comparable<T>> T choose(String field, T current, T value, List<String> before,
			List<String> entered) {
		if (current != null && !before.contains(field)) {
			if (value != null && value.compareTo(current) != 0) {
				throw new ReadFromInvoiceException(field);
			}
			return current;
		}
		if (value != null) {
			entered.add(field);
		}
		return value;
	}

	private static String gstin(String value) {
		return value == null || value.isBlank() ? null : value.replaceAll("\\s", "").toUpperCase(Locale.ROOT);
	}

	private static BigDecimal amount(BigDecimal value) {
		return value == null || value.signum() == 0 ? null : value;
	}

}
