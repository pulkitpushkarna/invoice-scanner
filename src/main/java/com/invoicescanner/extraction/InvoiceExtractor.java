package com.invoicescanner.extraction;

import com.invoicescanner.document.InvoiceDocument;

/** Reads an invoice with a vision model. Which one is used depends on {@link ExtractionProperties}. */
public interface InvoiceExtractor {

	/** The model's name, stored with each invoice. */
	String model();

	/** Throws an {@link ExtractionException} if the model gives no usable answer. */
	Extraction extract(InvoiceDocument document);

}
