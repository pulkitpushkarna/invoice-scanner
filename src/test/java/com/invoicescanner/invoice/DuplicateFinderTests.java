package com.invoicescanner.invoice;

import java.time.LocalDate;
import java.util.List;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;

class DuplicateFinderTests {

	@ParameterizedTest
	@CsvSource({ "Acme Ltd, 27AAPFU0939F1ZV, Other, 27AAPFU0939F1ZV, true",
			// Both GSTINs are valid, so these are two branches or two companies.
			"Acme Ltd, 27AAPFU0939F1ZV, Acme Ltd, 29AAGCB7383J1Z4, false",
			"Acme Ltd., , ACME LTD, 27AAPFU0939F1ZV, true",
			// The check digit shows that the second one was misread.
			"Acme Ltd, 27AAPFU0939F1ZV, Acme Ltd, 27AAPFU0939F1ZX, true",
			"Acme Ltd, , Globex, , false", ", , , , false" })
	void comparesVendors(String name, String gstin, String otherName, String otherGstin, boolean same) {
		assertThat(DuplicateFinder.sameVendor(invoice(name, gstin, null), invoice(otherName, otherGstin, null)))
			.isEqualTo(same);
	}

	@ParameterizedTest
	@CsvSource({ "2026-04-01, 2027-03-31, true", "2026-03-31, 2026-04-01, false", "2026-04-01, , true" })
	void comparesFinancialYears(LocalDate date, LocalDate other, boolean same) {
		assertThat(DuplicateFinder.sameFinancialYear(invoice(null, null, date), invoice(null, null, other)))
			.isEqualTo(same);
	}

	private static InvoiceData invoice(String vendorName, String vendorGstin, LocalDate date) {
		return new InvoiceData(vendorName, null, vendorGstin, null, null, null, "1", null, date, null, null, List.of(),
				null, null, null, null, null, null, null);
	}

}
