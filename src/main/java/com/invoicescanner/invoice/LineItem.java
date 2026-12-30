package com.invoicescanner.invoice;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.regex.Pattern;

/**
 * One billed row. Everything is copied from the invoice except {@code taxableAmount}, the row's
 * value before tax, which {@link TaxableAmounts} works out because many invoices print only a
 * tax-inclusive amount.
 */
public record LineItem(String description, BigDecimal quantity, BigDecimal unitPrice, BigDecimal discountPercent,
		BigDecimal amount, BigDecimal taxableAmount) {

	private static final Pattern CHARGE = Pattern
		.compile("(?i)\\b(freight|charges?|cartage|packing|delivery|transport|loading|insurance)\\b");

	private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);

	/**
	 * Quantity x unit price less discount, or null if either is unknown. The discount is ignored if
	 * the amount shows that the unit price already includes it.
	 */
	BigDecimal calculatedNet() {
		if (quantity == null || unitPrice == null) {
			return null;
		}
		BigDecimal undiscounted = quantity.multiply(unitPrice).setScale(2, RoundingMode.HALF_UP);
		if (!Amounts.differ(undiscounted, amount)) {
			return undiscounted;
		}
		BigDecimal discount = discountPercent == null ? BigDecimal.ZERO : discountPercent;
		return quantity.multiply(unitPrice)
			.multiply(HUNDRED.subtract(discount))
			.divide(HUNDRED, 2, RoundingMode.HALF_UP);
	}

	/** Freight and similar charges often have an amount but no quantity or rate. */
	boolean isCharge() {
		return quantity == null && unitPrice == null && amount != null && description != null
				&& CHARGE.matcher(description).find();
	}

	LineItem withTaxableAmount(BigDecimal value) {
		return new LineItem(description, quantity, unitPrice, discountPercent, amount, value);
	}

}
