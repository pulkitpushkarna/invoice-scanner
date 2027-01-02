package com.invoicescanner.extraction;

import java.math.BigDecimal;
import java.time.DateTimeException;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.Currency;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import com.invoicescanner.extraction.ExtractionException.Reason;
import com.invoicescanner.invoice.Gstin;
import com.invoicescanner.invoice.InvoiceData;
import com.invoicescanner.invoice.LineItem;
import com.invoicescanner.invoice.Party;
import com.invoicescanner.invoice.TaxableAmounts;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

import org.springframework.stereotype.Component;

/** Validates the model's JSON. Values that are not a real date or currency become null, never a guess. */
@Component
class ModelAnswerParser {

	private static final Pattern NUMERIC_DATE = Pattern.compile("(\\d{1,2})[./-](\\d{1,2})[./-](\\d{4})");

	private final JsonMapper mapper;

	ModelAnswerParser(JsonMapper mapper) {
		this.mapper = mapper;
	}

	private record Answer(Boolean handwritten, String vendorName, String vendorAddress, String vendorGstin,
			String customerName, String customerAddress, String customerGstin, String shippedToName,
			String shippedToAddress, String shippedToGstin, String invoiceNumber,
			String invoiceDateText, String invoiceDate, String dueDate, String currency, List<Row> lineItems,
			List<Charge> otherCharges,
			BigDecimal taxableAmount, BigDecimal subtotal, BigDecimal cgst, BigDecimal sgst, BigDecimal igst,
			BigDecimal tax, BigDecimal roundOff, BigDecimal total) {
	}

	private record Row(String description, BigDecimal quantity, BigDecimal rateInclTax, BigDecimal rateBeforeTax,
			BigDecimal discountPercent, BigDecimal amount) {

		/** With one rate column, the model may put it in either field; the amounts are checked later. */
		BigDecimal rate() {
			return rateBeforeTax == null ? rateInclTax : rateBeforeTax;
		}

	}

	private record Charge(String description, BigDecimal amount) {
	}

	Extraction parse(String json) {
		Answer answer;
		try {
			answer = mapper.readValue(json, Answer.class);
		}
		catch (JacksonException ex) {
			throw new ExtractionException(Reason.INVALID_RESPONSE, "The model returned invalid JSON", ex);
		}
		if (answer == null || answer.handwritten() == null || answer.lineItems() == null
				|| answer.lineItems().contains(null)) {
			throw new ExtractionException(Reason.INVALID_RESPONSE, "The model's JSON is missing required fields", null);
		}
		Stream<LineItem> rows = answer.lineItems()
			.stream()
			.map(item -> new LineItem(text(item.description()), number(item.quantity()), number(item.rate()),
					number(item.discountPercent()), number(item.amount()), null));
		Stream<LineItem> charges = answer.otherCharges() == null ? Stream.empty()
				: answer.otherCharges()
					.stream()
					.map(charge -> new LineItem(text(charge.description()), null, null, null, number(charge.amount()),
							null));
		// The model may list a charge in both places.
		List<LineItem> items = Stream.concat(rows, charges).distinct().toList();
		Party shippedTo = new Party(line(answer.shippedToName()), line(answer.shippedToAddress()),
				gstin(answer.shippedToGstin()));
		Party billedTo = new Party(line(answer.customerName()), line(answer.customerAddress()),
				gstin(answer.customerGstin()));
		Party customer = billedTo.completedFrom(shippedTo);
		// With the labels hidden, the model may give the customer's GSTIN as the vendor's, and the
		// vendor's as the invoice number.
		String vendorGstin = gstin(answer.vendorGstin());
		if (vendorGstin != null && vendorGstin.equals(customer.gstin())) {
			String number = gstin(answer.invoiceNumber());
			vendorGstin = Gstin.looksLike(number) && !number.equals(customer.gstin()) ? number : null;
		}
		boolean vendorGstinUncertain = vendorGstin == null && gstin(answer.vendorGstin()) != null;
		String currency = currency(answer.currency());
		String dateText = text(answer.invoiceDateText());
		LocalDate invoiceDate = "INR".equals(currency) ? indianDate(dateText, date(answer.invoiceDate()))
				: date(answer.invoiceDate());
		// A printed taxable amount is the pre-tax value; what looks like a subtotal may include tax.
		BigDecimal subtotal = number(answer.taxableAmount() == null ? answer.subtotal() : answer.taxableAmount());
		BigDecimal tax = number(answer.tax());
		BigDecimal roundOff = number(answer.roundOff());
		BigDecimal total = number(answer.total());
		return new Extraction(new InvoiceData(text(answer.vendorName()), line(answer.vendorAddress()),
				vendorGstin, customer.name(), customer.address(), customer.gstin(),
				invoiceNumber(answer.invoiceNumber()), dateText, invoiceDate,
				date(answer.dueDate()), currency,
				TaxableAmounts.fill(items, subtotal, tax, roundOff, total), subtotal, tax, gst(answer.cgst()),
				gst(answer.sgst()), gst(answer.igst()), roundOff, total), answer.handwritten(), customer.contradicts(shippedTo),
				vendorGstinUncertain);
	}

	/** Models sometimes write the word null instead of the JSON value. */
	private static String text(String value) {
		return value == null || value.isBlank() || value.strip().equalsIgnoreCase("null") ? null : value.strip();
	}

	private static LocalDate date(String value) {
		try {
			return text(value) == null ? null : LocalDate.parse(value.strip());
		}
		catch (DateTimeParseException ex) {
			return null;
		}
	}

	/** Numeric dates on Indian invoices are day first, whichever way round the model read them. */
	private static LocalDate indianDate(String written, LocalDate fallback) {
		Matcher matcher = NUMERIC_DATE.matcher(written == null ? "" : written);
		if (!matcher.matches()) {
			return fallback;
		}
		try {
			return LocalDate.of(Integer.parseInt(matcher.group(3)), Integer.parseInt(matcher.group(2)),
					Integer.parseInt(matcher.group(1)));
		}
		catch (DateTimeException ex) {
			return null;
		}
	}

	private static String line(String value) {
		return text(value) == null ? null : value.strip().replaceAll("\\s+", " ");
	}

	private static String gstin(String value) {
		return text(value) == null ? null : Gstin.repair(value.replaceAll("\\s", "").toUpperCase(Locale.ROOT));
	}

	/** If the number's label is hidden, the model may pick up the seller's GSTIN instead. */
	private static String invoiceNumber(String value) {
		String number = text(value);
		return Gstin.looksLike(number) ? null : number;
	}

	private static String currency(String value) {
		try {
			return text(value) == null ? null
					: Currency.getInstance(value.strip().toUpperCase(Locale.ROOT)).getCurrencyCode();
		}
		catch (IllegalArgumentException ex) {
			return null;
		}
	}

	/** Forms often print 0.00 for the GST that does not apply. */
	private static BigDecimal gst(BigDecimal value) {
		BigDecimal number = number(value);
		return number == null || number.signum() == 0 ? null : number;
	}

	/** Rejects runaway digits, which no invoice contains and Decimal128 may not hold. */
	private static BigDecimal number(BigDecimal value) {
		if (value != null && (value.precision() > 20 || Math.abs(value.scale()) > 10)) {
			throw new ExtractionException(Reason.INVALID_RESPONSE, "The model returned an implausible number", null);
		}
		return value;
	}

}
