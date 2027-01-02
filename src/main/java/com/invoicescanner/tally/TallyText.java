package com.invoicescanner.tally;

public final class TallyText {

	private TallyText() {
	}

	/** Control characters are not allowed in XML, and would make Tally reject the whole file. */
	public static String clean(String text) {
		return text.replaceAll("[\\p{Cntrl}\\s]+", " ").strip();
	}

}
