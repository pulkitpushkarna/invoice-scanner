package com.invoicescanner.statement;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;

import com.invoicescanner.document.InvalidDocumentException;
import com.invoicescanner.document.InvalidDocumentException.Reason;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;

class AxisStatementReaderTests {

	private final AxisStatementReader reader = new AxisStatementReader();

	private static StatementPdf statement() {
		return new StatementPdf("01-06-2026", "30-06-2026").opening("1000.00")
			.row("02-06-2026", "58475", "100.50", null, "899.50", "NEFT/SK/AXSK000000000001/3207/PAPER",
					"SUPPLIES AND /HDFC BANK")
			.newPage()
			.row("03-06-2026", null, null, "2,000.00", "2,899.50", "NEFT/HDFC00000001/ACME/HDFC BANK");
	}

	@Test
	void readsEveryColumnOnEveryPage() throws IOException {
		ParsedStatement read = reader.read(statement().totals("100.50", "2000.00", "2899.50").bytes());
		assertThat(read.accountHolder()).isEqualTo("ACME TRADERS");
		assertThat(read.accountNumber()).isEqualTo("900000000001234");
		assertThat(read.currency()).isEqualTo("INR");
		assertThat(read.from()).isEqualTo(LocalDate.of(2026, 6, 1));
		assertThat(read.to()).isEqualTo(LocalDate.of(2026, 6, 30));
		assertThat(read.lines()).containsExactly(
				new StatementLine(LocalDate.of(2026, 6, 2), "58475",
						"NEFT/SK/AXSK000000000001/3207/PAPER SUPPLIES AND /HDFC BANK", new BigDecimal("100.50"), null,
						new BigDecimal("899.50")),
				new StatementLine(LocalDate.of(2026, 6, 3), null, "NEFT/HDFC00000001/ACME/HDFC BANK", null,
						new BigDecimal("2000.00"), new BigDecimal("2899.50")));
		assertThat(StatementChecks.problems(read)).isEmpty();
	}

	@Test
	void joinsAWordThatWasCutAtTheEdge() throws IOException {
		ParsedStatement read = reader.read(new StatementPdf("01-06-2026", "30-06-2026").opening("10.00")
			.row("02-06-2026", null, "1.00", null, "9.00", "IMPS/P2A/617419426423/KrishnaTradingCo/X50", "1199/BANK/")
			.row("02-06-2026", null, "1.00", null, "8.00", "ACH-DR-SOME BANK LIMITED-", "0000156590037-UTIB000000")
			.totals("2.00", "0.00", "8.00")
			.bytes());
		assertThat(read.lines()).extracting(StatementLine::description)
			.containsExactly("IMPS/P2A/617419426423/KrishnaTradingCo/X501199/BANK/",
					"ACH-DR-SOME BANK LIMITED-0000156590037-UTIB000000");
	}

	@Test
	void reportsAmountsThatDoNotAddUp() throws IOException {
		ParsedStatement read = reader.read(new StatementPdf("01-06-2026", "30-06-2026").opening("1000.00")
			.row("02-06-2026", null, "100.00", null, "890.00", "TRF/ONE/TRF")
			.row("03-06-2026", null, "10.00", null, "880.00", "TRF/TWO/TRF")
			.row("01-07-2026", null, null, null, "880.00", "TRF/THREE/TRF")
			.totals("120.00", "0.00", "880.00")
			.bytes());
		assertThat(StatementChecks.problems(read)).satisfiesExactly(
				problem -> assertThat(problem).startsWith("2 transactions do not agree").endsWith("2026-06-02"),
				problem -> assertThat(problem).startsWith("1 transaction is dated outside"),
				problem -> assertThat(problem).contains("total of the debits", "120.00", "110.00"));
	}

	@Test
	void reportsAStatementThatIsCutOff() throws IOException {
		assertThat(StatementChecks.problems(reader.read(statement().bytes()))).containsExactly(
				"The total of the debits was not found", "The total of the credits was not found",
				"The closing balance was not found");
	}

	@Test
	void refusesOtherFiles() throws IOException {
		refuses(new byte[0], Reason.EMPTY);
		refuses(Files.readAllBytes(Path.of("samples/handwritten.jpg")), Reason.UNSUPPORTED_TYPE);
		refuses(Files.readAllBytes(Path.of("samples/digital.pdf")), Reason.UNREADABLE);
		refuses(Files.readAllBytes(Path.of("samples/scanned.pdf")), Reason.UNREADABLE);
		refuses("%PDF-1.4 damaged".getBytes(), Reason.UNREADABLE);
	}

	private void refuses(byte[] content, Reason reason) {
		assertThatExceptionOfType(InvalidDocumentException.class).isThrownBy(() -> reader.read(content))
			.satisfies(ex -> assertThat(ex.reason()).isEqualTo(reason));
	}

}
