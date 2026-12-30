package com.invoicescanner.invoice;

import java.math.BigDecimal;
import java.util.List;
import java.util.Objects;
import java.util.function.Function;

/** Decides whether printed line amounts exclude tax, by checking which reading matches the subtotal. */
public final class TaxableAmounts {

	private TaxableAmounts() {
	}

	/** Fills in each line's taxable amount, leaving it null where the invoice does not settle it. */
	public static List<LineItem> fill(List<LineItem> items, BigDecimal subtotal, BigDecimal tax, BigDecimal roundOff,
			BigDecimal total) {
		// A subtotal that contradicts the total may itself include tax, so it proves nothing.
		boolean trusted = !Amounts.totalsConflict(subtotal, tax, roundOff, total);
		if (trusted && addsUp(items, LineItem::amount, subtotal)) {
			return items.stream().map(item -> item.withTaxableAmount(item.amount())).toList();
		}
		if (trusted && addsUp(items, LineItem::calculatedNet, subtotal)) {
			return items.stream().map(item -> item.withTaxableAmount(item.calculatedNet())).toList();
		}
		return items.stream()
			.map(item -> item.withTaxableAmount(
					item.isCharge() || !Amounts.differ(item.amount(), item.calculatedNet()) ? item.amount() : null))
			.toList();
	}

	static boolean addsUp(List<LineItem> items, Function<LineItem, BigDecimal> value, BigDecimal subtotal) {
		List<BigDecimal> values = items.stream().map(value).toList();
		return !values.isEmpty() && values.stream().allMatch(Objects::nonNull)
				&& !Amounts.differ(values.stream().reduce(BigDecimal.ZERO, BigDecimal::add), subtotal);
	}

}
