package com.invoicescanner.invoice;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.springframework.stereotype.Component;

/** Finds the reasons a person should check an extracted invoice. */
@Component
class InvoiceReviewer {

	private static final Pattern NUMERIC_DATE = Pattern.compile("\\s*(\\d{1,2})[./-](\\d{1,2})[./-]\\d{2,4}\\s*");

	List<String> review(InvoiceData data) {
		List<String> reasons = new ArrayList<>();
		requireValue(reasons, "vendorName", data.vendorName());
		requireValue(reasons, "customerName", data.customerName());
		requireValidGstin(reasons, "vendorGstin", data.vendorGstin());
		requireValidGstin(reasons, "customerGstin", data.customerGstin());
		requireValue(reasons, "invoiceNumber", data.invoiceNumber());
		requireValue(reasons, "invoiceDate", data.invoiceDate());
		requireValue(reasons, "currency", data.currency());
		requireValue(reasons, "subtotal", data.subtotal());
		requireValue(reasons, "total", data.total());
		// Cash sales have no registered customer.
		if ("INR".equals(data.currency()) && data.customerGstin() == null
				&& !"cash".equalsIgnoreCase(data.customerName())) {
			reasons.add("customerGstin is missing");
		}
		// An invoice without tax is fine when the subtotal is also the total.
		if (data.totalTax() == null && (data.subtotal() == null || Amounts.differ(data.subtotal(), data.total()))) {
			reasons.add("tax is missing");
		}
		if (!"INR".equals(data.currency()) && isAmbiguous(data.invoiceDateText())) {
			reasons.add("invoiceDate is ambiguous: \"" + data.invoiceDateText() + "\" could be day or month first");
		}
		if (data.invoiceDate() != null && data.dueDate() != null && data.dueDate().isBefore(data.invoiceDate())) {
			reasons.add("dueDate is before invoiceDate");
		}
		reviewLineItems(reasons, data);
		if (data.hasGst() && data.tax() != null && Amounts.differ(data.gst(), data.tax())) {
			reasons.add("cgst + sgst + igst does not equal tax");
		}
		// The law sets them to the same rate.
		if ((data.cgst() != null || data.sgst() != null) && Amounts.differ(data.cgst(), data.sgst())) {
			reasons.add("cgst and sgst are not equal");
		}
		if (Amounts.totalsConflict(data.subtotal(), data.totalTax(), data.roundOff(), data.total())) {
			reasons.add("subtotal + tax + round-off does not equal total");
		}
		return List.copyOf(reasons);
	}

	/**
	 * Tells whether an Indian invoice has tax without saying which. Apart from the review above, as
	 * reading the invoice again would not help when it is not printed.
	 */
	List<String> reviewGst(InvoiceData data) {
		return "INR".equals(data.currency()) && data.tax() != null && data.tax().signum() > 0 && !data.hasGst()
				? List.of("cgst, sgst or igst is missing") : List.of();
	}

	private void reviewLineItems(List<String> reasons, InvoiceData data) {
		List<LineItem> items = data.lineItems();
		if (items.isEmpty()) {
			reasons.add("lineItems is missing");
			return;
		}
		for (int i = 0; i < items.size(); i++) {
			LineItem item = items.get(i);
			String name = "line item " + (i + 1);
			if (item.isCharge()) {
				continue;
			}
			if (item.description() == null || item.quantity() == null || item.unitPrice() == null
					|| item.amount() == null) {
				reasons.add(name + " has missing values");
			}
			else if (Amounts.differ(item.calculatedNet(), item.amount())
					&& Amounts.differ(item.calculatedNet(), item.taxableAmount())) {
				reasons.add(name + ": quantity x unit price less discount does not equal amount");
			}
		}
		if (data.subtotal() != null && items.stream().allMatch(item -> item.amount() != null)
				&& !TaxableAmounts.addsUp(items, LineItem::taxableAmount, data.subtotal())) {
			reasons.add("line items do not add up to subtotal");
		}
	}

	private static void requireValue(List<String> reasons, String field, Object value) {
		if (value == null) {
			reasons.add(field + " is missing");
		}
	}

	private static void requireValidGstin(List<String> reasons, String field, String value) {
		if (value != null && !Gstin.isValid(value)) {
			reasons.add(field + " is not a valid GSTIN, so a character was probably misread");
		}
	}

	private static boolean isAmbiguous(String date) {
		if (date == null) {
			return false;
		}
		// Dots are used day first, so only slashes and dashes are in doubt.
		Matcher matcher = NUMERIC_DATE.matcher(date);
		if (!matcher.matches() || date.contains(".")) {
			return false;
		}
		int first = Integer.parseInt(matcher.group(1));
		int second = Integer.parseInt(matcher.group(2));
		return first <= 12 && second <= 12 && first != second;
	}

}
