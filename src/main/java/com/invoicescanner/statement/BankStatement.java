package com.invoicescanner.statement;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;

/**
 * The stored record of one uploaded statement. Only the end of the account number is kept.
 * {@code newTransactions} counts those that no earlier statement had already brought in.
 */
@Document("bankStatements")
public record BankStatement(@Id String id, String fileName, String bank, String accountHolder, String accountEnding,
		String currency, LocalDate from, LocalDate to, BigDecimal openingBalance, BigDecimal closingBalance,
		BigDecimal totalDebit, BigDecimal totalCredit, int transactions, int newTransactions,
		List<String> reviewReasons, Instant createdAt, String companyId, String uploadedBy) {
}
