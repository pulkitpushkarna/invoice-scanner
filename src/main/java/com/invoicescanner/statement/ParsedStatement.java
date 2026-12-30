package com.invoicescanner.statement;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/** A statement as printed, before any check. The balances and totals are null when they were not found. */
record ParsedStatement(String bank, String accountHolder, String accountNumber, String currency, LocalDate from,
		LocalDate to, BigDecimal openingBalance, BigDecimal closingBalance, BigDecimal totalDebit,
		BigDecimal totalCredit, List<StatementLine> lines) {
}
