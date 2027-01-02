package com.invoicescanner.invoice;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Function;
import java.util.stream.Stream;

import com.invoicescanner.tally.TallyLedger;
import com.invoicescanner.tally.TallyText;
import com.invoicescanner.tally.TallyVoucher;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * Turns invoices into purchase or sales vouchers for TallyPrime. An invoice is only booked when it is
 * certain how; the others are left out with the reason.
 */
final class InvoiceTally {

	/** Every Tally company has this ledger. */
	private static final String CASH = "Cash";

	enum Kind {

		PURCHASES("Purchase", "Sundry Creditors"), SALES("Sales", "Sundry Debtors");

		private final String voucherType;

		private final String partyGroup;

		Kind(String voucherType, String partyGroup) {
			this.voucherType = voucherType;
			this.partyGroup = partyGroup;
		}

	}

	/** The names of ledgers that have to exist in Tally. {@code account} is for the taxable amount. */
	record Ledgers(@NotBlank @Size(max = 200) String account, @NotBlank @Size(max = 200) String cgst,
			@NotBlank @Size(max = 200) String sgst, @NotBlank @Size(max = 200) String igst,
			@NotBlank @Size(max = 200) String roundOff) {
	}

	/** What goes to each ledger, all invoices together. {@code account} is the taxable amount. */
	record Booked(BigDecimal account, BigDecimal cgst, BigDecimal sgst, BigDecimal igst, BigDecimal roundOff,
			BigDecimal total) {
	}

	record LeftOut(String id, String invoiceNumber, String fileName, String reason) {
	}

	/** An invoice that can be booked. The amounts add up exactly, {@code rounding} included. */
	private record Entry(LocalDate date, String number, String party, String partyGstin,
			BigDecimal taxable, BigDecimal cgst, BigDecimal sgst, BigDecimal igst, BigDecimal rounding,
			BigDecimal total) {
	}

	private final Kind kind;

	private final List<Entry> entries = new ArrayList<>();

	private final List<LeftOut> leftOut = new ArrayList<>();

	/** The spelling to use for each GSTIN and each name, so that one party gets one ledger. */
	private final Map<String, String> spellings = new HashMap<>();

	private int otherKind;

	/** @param all every invoice of the company, oldest first, so that each export spells names the same */
	InvoiceTally(InvoiceTallyRequest request, List<Invoice> all) {
		this.kind = request.kind();
		Map<String, List<InvoiceData>> booked = new HashMap<>();
		for (Invoice invoice : all) {
			InvoiceData data = invoice.data();
			if (data != null) {
				learn(data.vendorName(), data.vendorGstin());
				learn(data.customerName(), data.customerGstin());
			}
			if ((request.id() != null && !request.id().equals(invoice.id()))
					|| (data != null && data.invoiceDate() != null && !request.covers(data.invoiceDate()))) {
				continue;
			}
			if (data != null && request.gstin().equals(kind == Kind.SALES ? data.customerGstin() : data.vendorGstin())) {
				otherKind++;
				continue;
			}
			String problem = problem(request, invoice);
			if (problem == null) {
				List<InvoiceData> sameNumber = booked.computeIfAbsent(
						data.invoiceNumber().replaceAll("\\s", "").toLowerCase(Locale.ROOT),
						number -> new ArrayList<>());
				if (sameNumber.stream()
					.anyMatch(earlier -> DuplicateFinder.sameVendor(earlier, data)
							&& DuplicateFinder.sameFinancialYear(earlier, data))) {
					problem = "The same invoice was uploaded more than once, and is exported only once";
				}
				else {
					sameNumber.add(data);
					entries.add(entry(data));
				}
			}
			if (problem != null) {
				leftOut.add(new LeftOut(invoice.id(), data == null ? null : data.invoiceNumber(), invoice.fileName(),
						problem));
			}
		}
		entries.sort(Comparator.comparing(Entry::date).thenComparing(Entry::number));
	}

	int count() {
		return entries.size();
	}

	Booked booked() {
		return new Booked(sum(Entry::taxable), sum(Entry::cgst), sum(Entry::sgst), sum(Entry::igst),
				sum(Entry::rounding), sum(Entry::total));
	}

	private BigDecimal sum(Function<Entry, BigDecimal> amount) {
		return entries.stream().map(amount).reduce(BigDecimal.ZERO, BigDecimal::add);
	}

	List<LeftOut> leftOut() {
		return leftOut;
	}

	/** How many were sales when purchases were asked for, or the reverse. */
	int otherKind() {
		return otherKind;
	}

	/** Only the other parties. The ledgers for the amounts have to exist, as Tally's GST settings are in them. */
	List<TallyLedger> ledgers() {
		Map<String, TallyLedger> ledgers = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
		for (Entry entry : entries) {
			if (!entry.party().equals(CASH)) {
				ledgers.putIfAbsent(entry.party(), new TallyLedger(entry.party(), kind.partyGroup));
			}
		}
		return List.copyOf(ledgers.values());
	}

	List<TallyVoucher> vouchers(Ledgers ledgers) {
		return entries.stream().map(entry -> voucher(entry, ledgers)).toList();
	}

	private TallyVoucher voucher(Entry entry, Ledgers ledgers) {
		boolean sale = kind == Kind.SALES;
		List<TallyVoucher.Line> lines = new ArrayList<>();
		// A customer owes the company, and the company owes a supplier.
		lines.add(new TallyVoucher.Line(entry.party(), entry.total(), sale));
		lines.add(new TallyVoucher.Line(ledgers.account(), entry.taxable(), !sale));
		addTax(lines, ledgers.cgst(), entry.cgst(), !sale);
		addTax(lines, ledgers.sgst(), entry.sgst(), !sale);
		addTax(lines, ledgers.igst(), entry.igst(), !sale);
		if (entry.rounding().signum() != 0) {
			lines.add(new TallyVoucher.Line(ledgers.roundOff(), entry.rounding().abs(),
					(entry.rounding().signum() < 0) == sale));
		}
		String narration = "Invoice no. " + entry.number()
				+ (entry.partyGstin() == null ? "" : ", GSTIN " + entry.partyGstin());
		return new TallyVoucher(entry.date(), kind.voucherType, sale ? entry.number() : null, entry.number(), narration,
				entry.party(), entry.partyGstin(), lines);
	}

	private static void addTax(List<TallyVoucher.Line> lines, String ledger, BigDecimal amount, boolean debit) {
		if (amount.signum() > 0) {
			lines.add(new TallyVoucher.Line(ledger, amount, debit));
		}
	}

	/** Returns why the invoice cannot be booked, or null. */
	private String problem(InvoiceTallyRequest request, Invoice invoice) {
		InvoiceData data = invoice.data();
		if (data == null) {
			return "It could not be read";
		}
		boolean sale = kind == Kind.SALES;
		String ownGstin = sale ? data.vendorGstin() : data.customerGstin();
		// For a single invoice, the person has just entered it.
		if (ownGstin == null && request.id() == null) {
			return "The GSTIN of the " + (sale ? "seller" : "buyer") + " is missing. Open the invoice to enter it";
		}
		if (ownGstin != null && !ownGstin.equals(request.gstin())) {
			return "Your GSTIN is not on it as the " + (sale ? "seller" : "buyer");
		}
		if (invoice.status() != InvoiceStatus.COMPLETED && !request.allowsReview()) {
			return "It needs review";
		}
		if (!"INR".equals(data.currency())) {
			return "It is not in rupees";
		}
		if (isBlank(data.invoiceNumber())) {
			return "The invoice number is missing";
		}
		if (data.invoiceDate() == null) {
			return "The invoice date is missing";
		}
		if (isBlank(sale ? data.customerName() : data.vendorName())) {
			return "The name of the " + (sale ? "customer" : "seller") + " is missing";
		}
		if (data.subtotal() == null || data.total() == null) {
			return "The taxable amount or the total is missing";
		}
		if (data.subtotal().signum() <= 0 || data.total().signum() <= 0
				|| Stream.of(data.tax(), data.cgst(), data.sgst(), data.igst())
					.anyMatch(tax -> tax != null && tax.signum() < 0)) {
			return "An amount is zero or negative";
		}
		BigDecimal tax = data.totalTax() == null ? BigDecimal.ZERO : data.totalTax();
		if (Amounts.totalsConflict(data.subtotal(), tax, data.roundOff(), data.total())) {
			return data.totalTax() == null ? "The tax is missing" : "The amounts do not add up to the total";
		}
		if (tax.signum() > 0 && !data.hasGst()) {
			return "CGST, SGST or IGST is missing. Open the invoice to enter it";
		}
		if (data.hasGst() && Amounts.differ(data.gst(), tax)) {
			return "CGST, SGST and IGST do not add up to the tax";
		}
		return null;
	}

	private Entry entry(InvoiceData data) {
		boolean sale = kind == Kind.SALES;
		String partyGstin = sale ? data.customerGstin() : data.vendorGstin();
		BigDecimal taxable = money(data.subtotal());
		BigDecimal cgst = money(data.cgst());
		BigDecimal sgst = money(data.sgst());
		BigDecimal igst = money(data.igst());
		BigDecimal total = money(data.total());
		String party = isCash(data, sale) ? CASH : spelling(sale ? data.customerName() : data.vendorName(), partyGstin);
		return new Entry(data.invoiceDate(), data.invoiceNumber().strip(), party, partyGstin, taxable, cgst, sgst, igst,
				total.subtract(taxable).subtract(cgst).subtract(sgst).subtract(igst), total);
	}

	private static BigDecimal money(BigDecimal value) {
		return (value == null ? BigDecimal.ZERO : value).setScale(2, RoundingMode.HALF_UP);
	}

	private static boolean isCash(InvoiceData data, boolean sale) {
		return sale && data.customerGstin() == null && data.customerName() != null
				&& CASH.equalsIgnoreCase(data.customerName().strip());
	}

	/** The first spelling stays, so that later exports use the ledgers that earlier ones created. */
	private void learn(String name, String gstin) {
		if (isBlank(name)) {
			return;
		}
		String spelling = spellings.computeIfAbsent(nameKey(name), key -> TallyText.clean(name));
		if (Gstin.isValid(gstin)) {
			spellings.putIfAbsent(gstin, spelling);
		}
	}

	private String spelling(String name, String gstin) {
		String known = Gstin.isValid(gstin) ? spellings.get(gstin) : null;
		return known == null ? spellings.get(nameKey(name)) : known;
	}

	private static String nameKey(String name) {
		// A prefix, as a name could look like a GSTIN.
		return "name:" + DuplicateFinder.plain(name);
	}

	private static boolean isBlank(String text) {
		return text == null || text.isBlank();
	}

}
