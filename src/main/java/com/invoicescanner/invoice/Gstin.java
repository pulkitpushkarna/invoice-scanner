package com.invoicescanner.invoice;

import java.util.regex.Pattern;

/** Indian GST registration number. Its last character is a check digit, which exposes misread characters. */
public final class Gstin {

	private static final Pattern FORMAT = Pattern.compile("\\d{2}[A-Z]{5}\\d{4}[A-Z][0-9A-Z]{3}");

	private Gstin() {
	}

	/** Digits and the letters they are mistaken for, at the same index. */
	private static final String DIGITS = "015826";

	private static final String LETTERS = "OISBZG";

	/**
	 * Puts right a letter read as a similar digit, or the reverse, using the fixed pattern of letters
	 * and digits. The result is used only if its check digit then agrees.
	 */
	public static String repair(String value) {
		if (value == null || value.length() != 15 || isValid(value)) {
			return value;
		}
		StringBuilder fixed = new StringBuilder(value);
		for (int i = 0; i < 12; i++) {
			boolean digit = i < 2 || (i >= 7 && i < 11);
			int found = (digit ? LETTERS : DIGITS).indexOf(value.charAt(i));
			if (found >= 0) {
				fixed.setCharAt(i, (digit ? DIGITS : LETTERS).charAt(found));
			}
		}
		return isValid(fixed.toString()) ? fixed.toString() : value;
	}

	/** True for text shaped like a GSTIN, even one with misread characters. */
	public static boolean looksLike(String value) {
		return value != null && value.matches("\\d{2}[0-9A-Z]{11}Z[0-9A-Z]");
	}

	static boolean isValid(String value) {
		if (value == null || !FORMAT.matcher(value).matches()) {
			return false;
		}
		int sum = 0;
		for (int i = 0; i < 14; i++) {
			int product = Character.digit(value.charAt(i), 36) * (1 + i % 2);
			sum += product / 36 + product % 36;
		}
		return Character.digit(value.charAt(14), 36) == (36 - sum % 36) % 36;
	}

}
