package com.invoicescanner.statement;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import com.fasterxml.jackson.annotation.JsonIgnore;

import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;

/**
 * A transaction, stored once however many statements contain it. Its id is made from its content,
 * which is how it is recognised in another statement. {@code dayOrder} is its place within its day.
 * {@code party} is the name that the bank printed. Only when there is none, an admin can enter one,
 * which is kept apart as {@code enteredParty}.
 */
@Document("bankTransactions")
public record BankTransaction(@Id String id, @JsonIgnore String companyId, @JsonIgnore List<String> statementIds,
		LocalDate date, int dayOrder, String chequeNumber, String description, TransactionType type, String reference,
		String party, String enteredParty, BigDecimal debit, BigDecimal credit, BigDecimal balance) {
}
