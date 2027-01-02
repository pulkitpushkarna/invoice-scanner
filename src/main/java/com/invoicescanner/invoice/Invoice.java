package com.invoicescanner.invoice;

import java.time.Instant;
import java.util.List;

import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;

/**
 * The stored record of one upload. {@code sourceType} and {@code data} are null when extraction failed.
 * {@code uploadedBy} is the name of the user, kept after the user is deleted. It and {@code companyId}
 * are null for uploads by the machine client. {@code enteredFields} names the values in {@code data}
 * that a person entered because the invoice did not show them.
 */
@Document("invoices")
public record Invoice(@Id String id, String fileName, int pageCount, SourceType sourceType, InvoiceStatus status,
		List<String> reviewReasons, String error, String model, InvoiceData data, Instant createdAt, String companyId,
		String uploadedBy, List<String> enteredFields) {

	public Invoice {
		// Invoices stored by earlier versions do not have it.
		enteredFields = enteredFields == null ? List.of() : List.copyOf(enteredFields);
	}

}
