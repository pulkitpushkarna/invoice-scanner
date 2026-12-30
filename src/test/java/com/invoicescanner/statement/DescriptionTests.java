package com.invoicescanner.statement;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;

class DescriptionTests {

	@ParameterizedTest
	@CsvSource(delimiter = '|', textBlock = """
			RTGS/SK/UTIBR52026071000000001/3207/PAPER CARS PRIVA/HDFC BANK | RTGS | UTIBR52026071000000001 | PAPER CARS PRIVA
			RTGS/HDFCR52026080300000001/SOME ONE/HDFC BANK//FAST/FAST | RTGS | HDFCR52026080300000001 | SOME ONE
			NEFT/MB/AXOMB00000000001/PAPER TRADING CO./CENTRAL BANK/ | NEFT | AXOMB00000000001 | PAPER TRADING CO
			IMPS/P2A/617419426423/PaperTradingCo/X501199/ICICIBANKLTD/ | IMPS | 617419426423 | PaperTradingCo
			IMPS/P2A/618317039355//X030589/AXB/ | IMPS | 618317039355 |
			CLG/507310/040726/State Bank/SOME ONE | CHEQUE | 507310 | SOME ONE
			Clg/106547/Union Bank /060726/ | CHEQUE | 106547 |
			Clg/SHREE PAPER/FEDERAL BANK L | CHEQUE | | SHREE PAPER
			BRN-CLG-CHQ PAID TO Shree Paper/STATE BANK OF | CHEQUE | | Shree Paper
			BRN-OW RTN CLG: REJECT:106547:Advice not received | CHEQUE_RETURN | 106547 |
			TRF/3207/SOME ONE /trf | TRANSFER | | SOME ONE
			TRF/SOME ONE / | TRANSFER | | SOME ONE
			INB/IFT/PAPER INFRATECH LIMITED/TPARTY TR | TRANSFER | | PAPER INFRATECH LIMITED
			MOB/SELFFT/900000000000001/900000000000002 | TRANSFER | |
			ACH-DR-TP ACH PAPERHOUSING-2256894201-UTIB000502260 | AUTO_DEBIT | 2256894201 | PAPERHOUSING
			CreditCard Payment XX 0000 Ref#Z0Q9K13O7G4Z4R | CARD_PAYMENT | Z0Q9K13O7G4Z4R |
			Sign verf chrgs-(UTIB0012082600054850_0826 | CHARGE | |
			SOMETHING NEW | OTHER | |
			""")
	void understandsTheBanksDescriptions(String text, TransactionType type, String reference, String party) {
		assertThat(Description.of(text)).isEqualTo(new Description(type, reference, party));
	}

}
