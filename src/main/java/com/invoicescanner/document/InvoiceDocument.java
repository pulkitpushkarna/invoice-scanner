package com.invoicescanner.document;

import java.util.List;
import java.util.function.Supplier;

/**
 * An upload in the form the model reads: a PNG image of each page, plus its text where that is reliable.
 * {@code retries} are other renderings of the same photo to try, in order, if this one reads badly.
 */
public record InvoiceDocument(List<Page> pages, List<Supplier<InvoiceDocument>> retries) {

	public InvoiceDocument(List<Page> pages) {
		this(pages, List.of());
	}


	public sealed interface Page {

		byte[] png();

	}

	public record TextPage(String text, byte[] png) implements Page {
	}

	public record ImagePage(byte[] png) implements Page {
	}

	public int pageCount() {
		return pages.size();
	}

	/** True if every page has a usable text layer. */
	public boolean isDigital() {
		return pages.stream().allMatch(TextPage.class::isInstance);
	}

}
