package com.invoicescanner.invoice;

import java.time.LocalDate;
import java.util.Locale;
import java.util.Optional;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Component;

/** Finds an invoice that a company has uploaded before. */
@Component
class DuplicateFinder {

	private final InvoiceRepository repository;

	DuplicateFinder(InvoiceRepository repository) {
		this.repository = repository;
	}

	/** Returns the first upload of the same invoice. */
	Optional<Invoice> find(String companyId, InvoiceData data) {
		if (data.invoiceNumber() == null || data.invoiceNumber().isBlank()) {
			return Optional.empty();
		}
		return repository
			.findByCompanyIdAndDataInvoiceNumberRegex(companyId, sameNumber(data.invoiceNumber()),
					Sort.by("createdAt"))
			.stream()
			.filter(earlier -> sameVendor(earlier.data(), data) && sameFinancialYear(earlier.data(), data))
			.findFirst();
	}

	/** Ignores case and spaces. Other characters count, as 1-23 and 12-3 are different invoices. */
	private static String sameNumber(String number) {
		return number.codePoints()
			.filter(character -> !Character.isWhitespace(character))
			.mapToObj(character -> Pattern.quote(Character.toString(character)))
			.collect(Collectors.joining("\\s*", "(?i)^\\s*", "\\s*$"));
	}

	/** The name decides when a GSTIN is missing or misread. */
	static boolean sameVendor(InvoiceData first, InvoiceData second) {
		if (Gstin.isValid(first.vendorGstin()) && Gstin.isValid(second.vendorGstin())) {
			return first.vendorGstin().equals(second.vendorGstin());
		}
		String name = plain(first.vendorName());
		return !name.isEmpty() && name.equals(plain(second.vendorName()));
	}

	/** Only the letters and digits, in lower case. */
	static String plain(String name) {
		return name == null ? "" : name.replaceAll("[^\\p{L}\\p{M}\\p{N}]", "").toLowerCase(Locale.ROOT);
	}

	/** Many vendors start again at number 1 each April. A missing date does not rule out a duplicate. */
	static boolean sameFinancialYear(InvoiceData first, InvoiceData second) {
		return first.invoiceDate() == null || second.invoiceDate() == null
				|| financialYear(first.invoiceDate()) == financialYear(second.invoiceDate());
	}

	private static int financialYear(LocalDate date) {
		return date.minusMonths(3).getYear();
	}

}
