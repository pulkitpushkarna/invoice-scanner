package com.invoicescanner.invoice;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import com.invoicescanner.security.Caller;
import com.invoicescanner.tally.TallyFile;
import com.invoicescanner.tally.TallyFormat;
import jakarta.validation.Valid;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/** Files with invoices for TallyPrime. Only company admins get here, see the security configuration. */
@RestController
@RequestMapping("/api/invoices/tally")
class InvoiceTallyController {

	private final InvoiceRepository repository;

	InvoiceTallyController(InvoiceRepository repository) {
		this.repository = repository;
	}

	/**
	 * What an export would contain.
	 * @param otherKind how many are sales when purchases were asked for, or the reverse
	 */
	record Check(int ready, int otherKind, InvoiceTally.Booked booked, List<InvoiceTally.LeftOut> leftOut) {
	}

	/** @param invoices how many invoices it is on, as the seller's or the buyer's */
	record GstinOnInvoices(String gstin, String name, long invoices) {
	}

	/** The GSTINs on the company's invoices, the most frequent first. One of them is most likely its own. */
	@GetMapping("/gstins")
	List<GstinOnInvoices> gstins(@AuthenticationPrincipal Caller caller) {
		Map<String, GstinOnInvoices> found = new LinkedHashMap<>();
		for (Invoice invoice : repository.findByCompanyIdOrderByCreatedAt(caller.user().companyId())) {
			InvoiceData data = invoice.data();
			if (data != null) {
				count(found, data.vendorGstin(), data.vendorName());
				count(found, data.customerGstin(), data.customerName());
			}
		}
		return found.values().stream().sorted(Comparator.comparing(GstinOnInvoices::invoices).reversed()).toList();
	}

	private static void count(Map<String, GstinOnInvoices> found, String gstin, String name) {
		if (Gstin.isValid(gstin)) {
			found.merge(gstin, new GstinOnInvoices(gstin, name, 1), (known, more) -> new GstinOnInvoices(gstin,
					known.name() == null ? more.name() : known.name(), known.invoices() + 1));
		}
	}

	@GetMapping("/check")
	Check check(@AuthenticationPrincipal Caller caller, @Valid InvoiceTallyRequest request) {
		InvoiceTally tally = tally(caller, request);
		return new Check(tally.count(), tally.otherKind(), tally.booked(), tally.leftOut());
	}

	@GetMapping
	ResponseEntity<byte[]> export(@AuthenticationPrincipal Caller caller, @Valid InvoiceTallyRequest request,
			@Valid InvoiceTally.Ledgers ledgers, @RequestParam TallyFile file,
			@RequestParam(defaultValue = "XML") TallyFormat format) {
		InvoiceTally tally = tally(caller, request);
		if (tally.count() == 0) {
			throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "There are no invoices to export");
		}
		String name = "tally-" + request.kind().name().toLowerCase(Locale.ROOT) + "-"
				+ file.name().toLowerCase(Locale.ROOT) + "-" + LocalDate.now(ZoneId.systemDefault());
		return format.download(name, file == TallyFile.LEDGERS ? format.ledgers(tally.ledgers())
				: format.vouchers(tally.vouchers(ledgers)));
	}

	private InvoiceTally tally(Caller caller, InvoiceTallyRequest request) {
		if (!Gstin.isValid(request.gstin())) {
			throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "This is not a valid GSTIN");
		}
		return new InvoiceTally(request, repository.findByCompanyIdOrderByCreatedAt(caller.user().companyId()));
	}

}
