package com.invoicescanner.statement;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

/** Compares what was read with the balances and totals that the bank printed. */
final class StatementChecks {

	private StatementChecks() {
	}

	/** Returns the problems found, in words for the user. */
	static List<String> problems(ParsedStatement statement) {
		List<String> problems = new ArrayList<>();
		List<StatementLine> lines = statement.lines();
		int wrong = 0;
		LocalDate firstWrong = null;
		int outside = 0;
		BigDecimal balance = statement.openingBalance();
		for (StatementLine line : lines) {
			boolean oneAmount = (line.debit() == null) != (line.credit() == null);
			if (!oneAmount || balance == null || line.balance() == null
					|| balance.add(signed(line)).compareTo(line.balance()) != 0) {
				wrong++;
				firstWrong = firstWrong == null ? line.date() : firstWrong;
			}
			if (line.date().isBefore(statement.from()) || line.date().isAfter(statement.to())) {
				outside++;
			}
			// Goes on from the printed balance, so that one bad row does not flag all rows after it.
			balance = line.balance();
		}
		if (statement.openingBalance() == null) {
			problems.add("The opening balance was not found");
		}
		if (wrong > 0) {
			problems.add(wrong + (wrong == 1 ? " transaction does" : " transactions do")
					+ " not agree with the running balance, the first on " + firstWrong);
		}
		if (outside > 0) {
			problems.add(outside + (outside == 1 ? " transaction is" : " transactions are")
					+ " dated outside the statement period");
		}
		compare(problems, "total of the debits", sum(lines, StatementLine::debit), statement.totalDebit());
		compare(problems, "total of the credits", sum(lines, StatementLine::credit), statement.totalCredit());
		compare(problems, "closing balance", balance, statement.closingBalance());
		return List.copyOf(problems);
	}

	private static void compare(List<String> problems, String what, BigDecimal read, BigDecimal printed) {
		if (printed == null) {
			problems.add("The " + what + " was not found");
		}
		else if (read == null || read.compareTo(printed) != 0) {
			problems.add("The " + what + " printed by the bank, " + printed.toPlainString()
					+ ", does not match the transactions that were read, " + (read == null ? "none" : read.toPlainString()));
		}
	}

	private static BigDecimal signed(StatementLine line) {
		return line.credit() != null ? line.credit() : line.debit().negate();
	}

	private static BigDecimal sum(List<StatementLine> lines, Function<StatementLine, BigDecimal> amount) {
		return lines.stream().map(amount).filter(value -> value != null).reduce(BigDecimal.ZERO, BigDecimal::add);
	}

}
