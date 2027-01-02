package com.invoicescanner.tally;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * One entry in Tally's books. The debits and credits are equal.
 * @param number null to let Tally number it
 * @param reference the number that the other party gave it, with its date, or null
 * @param partyGstin null if unknown
 */
public record TallyVoucher(LocalDate date, String type, String number, String reference, String narration,
		String party, String partyGstin, List<Line> lines) {

	public TallyVoucher {
		number = number == null ? null : TallyText.clean(number);
		reference = reference == null ? null : TallyText.clean(reference);
		narration = TallyText.clean(narration);
		party = TallyText.clean(party);
	}

	public record Line(String ledger, BigDecimal amount, boolean debit) {

		public Line {
			ledger = TallyText.clean(ledger);
		}

		/** In Tally's XML and JSON, a debit is a negative amount that is "deemed positive". */
		String signedAmount() {
			return (debit ? amount.negate() : amount).toPlainString();
		}

	}

}
