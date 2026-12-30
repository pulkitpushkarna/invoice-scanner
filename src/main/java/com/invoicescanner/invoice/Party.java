package com.invoicescanner.invoice;

import java.util.Locale;

/** A business named on an invoice. */
public record Party(String name, String address, String gstin) {

	/** A page curl usually hides the first letters of a line and distorts the next one or two. */
	private static final int MAX_DISTORTED = 2;

	private static final int MIN_MATCH = 6;

	private static final double MIN_VISIBLE = 0.7;

	/**
	 * Completes the billed party from the "Shipped to" box, which often repeats it in full where the
	 * left edge of "Billed to" is hidden. Nothing is taken from a box that may name someone else.
	 */
	public Party completedFrom(Party shippedTo) {
		if (isCutOffVersionOf(shippedTo)) {
			return new Party(shippedTo.name, shippedTo.address == null ? address : shippedTo.address,
					Gstin.isValid(gstin) ? gstin : shippedTo.gstin == null ? gstin : shippedTo.gstin);
		}
		if (sameName(shippedTo) && !conflictingGstin(shippedTo)) {
			return new Party(name, isCutOff(address, shippedTo.address) ? shippedTo.address : address,
					!Gstin.isValid(gstin) && Gstin.isValid(shippedTo.gstin) ? shippedTo.gstin : gstin);
		}
		return this;
	}

	private boolean isCutOffVersionOf(Party other) {
		String mine = letters(name);
		String full = letters(other.name);
		if (conflictingGstin(other) || mine.equals(full)) {
			return false;
		}
		for (int skip = 0; skip <= MAX_DISTORTED && mine.length() - skip >= MIN_MATCH; skip++) {
			if (full.endsWith(mine.substring(skip))) {
				return true;
			}
		}
		return false;
	}

	/** True if the address is the full one with a few characters missing and none changed. */
	private static boolean isCutOff(String visible, String full) {
		String part = letters(visible);
		String whole = letters(full);
		if (part.length() >= whole.length() || part.length() < whole.length() * MIN_VISIBLE) {
			return false;
		}
		int found = 0;
		for (int i = 0; i < whole.length() && found < part.length(); i++) {
			if (whole.charAt(i) == part.charAt(found)) {
				found++;
			}
		}
		return found == part.length();
	}

	/** True if both boxes carry the same GSTIN but different names, so one name was misread. */
	public boolean contradicts(Party other) {
		return gstin != null && gstin.equals(other.gstin) && name != null && other.name != null && !sameName(other);
	}

	private boolean sameName(Party other) {
		return !letters(name).isEmpty() && letters(name).equals(letters(other.name));
	}

	private boolean conflictingGstin(Party other) {
		return Gstin.isValid(gstin) && Gstin.isValid(other.gstin) && !gstin.equals(other.gstin);
	}

	private static String letters(String value) {
		return value == null ? "" : value.toUpperCase(Locale.ROOT).replaceAll("[^\\p{L}\\p{N}]", "");
	}

}
