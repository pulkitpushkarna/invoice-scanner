package com.invoicescanner.invoice;

import com.invoicescanner.extraction.ExtractionException;

/** Extraction failed and a FAILED record was stored under {@link #invoiceId()}. */
class ScanFailedException extends RuntimeException {

	private final String invoiceId;

	private final ExtractionException.Reason reason;

	ScanFailedException(String invoiceId, ExtractionException cause) {
		super(cause.getMessage(), cause);
		this.invoiceId = invoiceId;
		this.reason = cause.reason();
	}

	String invoiceId() {
		return invoiceId;
	}

	ExtractionException.Reason reason() {
		return reason;
	}

}
