package com.invoicescanner.extraction;

/** The model could not be reached or gave no usable answer. The message is safe to show to callers. */
public class ExtractionException extends RuntimeException {

	public enum Reason {

		UNAVAILABLE, TIMEOUT, INVALID_RESPONSE

	}

	private final Reason reason;

	public ExtractionException(Reason reason, String message, Throwable cause) {
		super(message, cause);
		this.reason = reason;
	}

	public Reason reason() {
		return reason;
	}

}
