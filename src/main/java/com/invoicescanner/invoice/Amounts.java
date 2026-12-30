package com.invoicescanner.invoice;

import java.math.BigDecimal;

final class Amounts {

	/** Allows for rounding on the invoice itself. */
	private static final BigDecimal TOLERANCE = new BigDecimal("0.02");

	private Amounts() {
	}

	/** An unknown amount differs from everything. */
	static boolean differ(BigDecimal a, BigDecimal b) {
		return a == null || b == null || a.subtract(b).abs().compareTo(TOLERANCE) > 0;
	}

	/** True if subtotal, tax and total are all known but do not add up. */
	static boolean totalsConflict(BigDecimal subtotal, BigDecimal tax, BigDecimal roundOff, BigDecimal total) {
		return subtotal != null && tax != null && total != null
				&& differ(subtotal.add(tax).add(roundOff == null ? BigDecimal.ZERO : roundOff), total);
	}

}
