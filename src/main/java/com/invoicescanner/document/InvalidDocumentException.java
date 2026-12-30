package com.invoicescanner.document;

/** The upload itself is the problem, so trying again with the same file will not help. */
public class InvalidDocumentException extends RuntimeException {

	public enum Reason {

		EMPTY, UNSUPPORTED_TYPE, UNREADABLE

	}

	private final Reason reason;

	public InvalidDocumentException(Reason reason, String message) {
		this(reason, message, null);
	}

	public InvalidDocumentException(Reason reason, String message, Throwable cause) {
		super(message, cause);
		this.reason = reason;
	}

	public Reason reason() {
		return reason;
	}

}
