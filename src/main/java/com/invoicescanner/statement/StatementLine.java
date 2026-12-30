package com.invoicescanner.statement;

import java.math.BigDecimal;
import java.time.LocalDate;

/** One transaction as printed. An amount that could not be read is null, like the column that is empty. */
record StatementLine(LocalDate date, String chequeNumber, String description, BigDecimal debit, BigDecimal credit,
		BigDecimal balance) {
}
