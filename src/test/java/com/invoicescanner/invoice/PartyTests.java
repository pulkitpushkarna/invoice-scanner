package com.invoicescanner.invoice;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;

class PartyTests {

	private static final String GSTIN = "27AAPFU0939F1ZV";

	private static final Party FULL = new Party("SAMPLE TRADING CO.", "12 Long Road", GSTIN);

	@ParameterizedTest
	@CsvSource({ "MPLE TRADING CO.", "IPLE TRADING CO.", "TRADING CO.", "ISAMPLE TRADING CO." })
	void completesANameWhoseStartIsHidden(String visible) {
		assertThat(new Party(visible, "2 Long Road", null).completedFrom(FULL)).isEqualTo(FULL);
		assertThat(new Party(visible, "2 Long Road", GSTIN).completedFrom(FULL)).isEqualTo(FULL);
	}

	@Test
	void keepsTheBilledAddressWhenTheNameIsComplete() {
		var billed = new Party("Sample Trading Co", "1 Head Office", null);
		assertThat(billed.completedFrom(FULL)).isEqualTo(new Party("Sample Trading Co", "1 Head Office", GSTIN));
	}

	@Test
	void completesAnAddressWhoseLinesAreCutOff() {
		var full = new Party("Sample", "UPPER FLOOR, 39/1 LONG ROAD", GSTIN);
		assertThat(new Party("Sample", "PER FLOOR, /1 LONG ROAD", GSTIN).completedFrom(full)).isEqualTo(full);
		var elsewhere = new Party("Sample", "UPPER FLOOR, 7 HIGH STREET", GSTIN);
		assertThat(elsewhere.completedFrom(full)).isEqualTo(elsewhere);
	}

	@Test
	void takesNothingFromAnotherParty() {
		var other = new Party("OTHER BUILDERS", "1 Head Office", null);
		assertThat(other.completedFrom(FULL)).isEqualTo(other);
		var empty = new Party(null, null, null);
		assertThat(empty.completedFrom(FULL)).isEqualTo(empty);
		assertThat(FULL.completedFrom(empty)).isEqualTo(FULL);
	}

	@Test
	void noticesDifferentNamesForOneGstin() {
		assertThat(new Party("SIMPLE TRADERS", null, GSTIN).contradicts(FULL)).isTrue();
		assertThat(FULL.contradicts(FULL)).isFalse();
	}

	@Test
	void repairsLookalikeCharactersOnlyWhenTheCheckDigitAgrees() {
		assertThat(Gstin.repair("27AAPFUO939F1ZV")).isEqualTo(GSTIN);
		assertThat(Gstin.repair("27AAPFU0938F1ZV")).isEqualTo("27AAPFU0938F1ZV");
		assertThat(Gstin.looksLike("27AAPFUS939F1ZV")).isTrue();
		assertThat(Gstin.looksLike("GT/26-27/0490")).isFalse();
	}

}
