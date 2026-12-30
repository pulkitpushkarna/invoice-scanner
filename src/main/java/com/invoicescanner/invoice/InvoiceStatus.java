package com.invoicescanner.invoice;

public enum InvoiceStatus {
	/** All expected fields are present and the amounts add up. */
	COMPLETED,
	/** Extracted, but a person should check it; see {@link Invoice#reviewReasons()}. */
	NEEDS_REVIEW,
	/** The model could not be reached or gave no usable answer; see {@link Invoice#error()}. */
	FAILED
}
