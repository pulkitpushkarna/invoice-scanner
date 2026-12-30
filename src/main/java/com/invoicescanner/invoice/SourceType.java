package com.invoicescanner.invoice;

public enum SourceType {
	/** Every page had a usable text layer. */
	DIGITAL,
	/** At least one page was read as an image, and the values are typed or printed. */
	SCANNED,
	/** At least one page was read as an image, and the model reported handwritten values. */
	HANDWRITTEN
}
