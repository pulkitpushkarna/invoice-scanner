package com.invoicescanner.invoice;

import java.time.LocalDate;

import jakarta.validation.constraints.NotNull;

/**
 * Which invoices to export.
 * @param gstin the company's own, which tells its purchases from its sales
 * @param id to export only this invoice, whatever its date and even if it needs review
 * @param from the first invoice date, and {@code to} the last; both optional
 * @param includeReview whether to export invoices that still need review
 */
record InvoiceTallyRequest(@NotNull InvoiceTally.Kind kind, @NotNull String gstin, String id, LocalDate from,
		LocalDate to, Boolean includeReview) {

	boolean allowsReview() {
		return id != null || Boolean.TRUE.equals(includeReview);
	}

	boolean covers(LocalDate date) {
		return id != null || ((from == null || !date.isBefore(from)) && (to == null || !date.isAfter(to)));
	}

}
