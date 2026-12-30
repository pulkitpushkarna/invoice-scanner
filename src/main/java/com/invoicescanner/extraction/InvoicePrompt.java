package com.invoicescanner.extraction;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;

import com.invoicescanner.document.InvoiceDocument;
import com.invoicescanner.document.InvoiceDocument.TextPage;

import org.springframework.core.io.ClassPathResource;

/** What every model is told. The images of the pages are sent beside it, in order. */
final class InvoicePrompt {

	static final String INSTRUCTIONS = resource("extraction/prompt.txt");

	/** The JSON schema of the answer. */
	static final String SCHEMA = resource("extraction/schema.json");

	private InvoicePrompt() {
	}

	static String describe(InvoiceDocument document) {
		StringBuilder text = new StringBuilder("Extract this invoice.");
		for (int i = 0; i < document.pageCount(); i++) {
			text.append("\n\n--- Page ").append(i + 1).append(" of ").append(document.pageCount()).append(" ---\n");
			text.append("See image ").append(i + 1);
			if (document.pages().get(i) instanceof TextPage(String layer, _)) {
				// Extracted text has exact characters but loses the columns, so the model needs both.
				text.append(". Its exact text, with columns possibly run together:\n").append(layer);
			}
		}
		return text.toString();
	}

	private static String resource(String path) {
		try {
			return new ClassPathResource(path).getContentAsString(StandardCharsets.UTF_8);
		}
		catch (IOException ex) {
			throw new UncheckedIOException(ex);
		}
	}

}
