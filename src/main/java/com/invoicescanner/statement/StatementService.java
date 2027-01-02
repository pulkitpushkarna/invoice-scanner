package com.invoicescanner.statement;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import com.invoicescanner.account.User;
import com.invoicescanner.document.InvalidDocumentException;
import com.invoicescanner.document.InvalidDocumentException.Reason;
import org.bson.types.ObjectId;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;

@Service
class StatementService {

	private final AxisStatementReader reader;

	private final StatementRepository statements;

	private final TransactionStore transactions;

	StatementService(AxisStatementReader reader, StatementRepository statements, TransactionStore transactions) {
		this.reader = reader;
		this.statements = statements;
		this.transactions = transactions;
	}

	BankStatement add(User user, String fileName, byte[] content) {
		ParsedStatement parsed = reader.read(content);
		if (parsed.lines().isEmpty() && parsed.openingBalance() == null) {
			throw new InvalidDocumentException(Reason.UNREADABLE, "No transactions were found in this statement");
		}
		String id = new ObjectId().toHexString();
		String account = parsed.accountNumber();
		List<BankTransaction> rows = transactions(user.companyId(), parsed);
		// The statement comes last, so that one that is listed always has its transactions.
		try {
			int added = transactions.add(id, rows);
			return statements.save(new BankStatement(id, fileName, parsed.bank(), parsed.accountHolder(),
					account.substring(Math.max(0, account.length() - 4)), parsed.currency(), parsed.from(), parsed.to(),
					parsed.openingBalance(), parsed.closingBalance(), parsed.totalDebit(), parsed.totalCredit(),
					rows.size(), added, StatementChecks.problems(parsed), Instant.now(), user.companyId(), user.name()));
		}
		catch (RuntimeException ex) {
			try {
				transactions.remove(user.companyId(), id);
			}
			catch (RuntimeException cleanup) {
				ex.addSuppressed(cleanup);
			}
			throw ex;
		}
	}

	private static List<BankTransaction> transactions(String companyId, ParsedStatement statement) {
		List<BankTransaction> transactions = new ArrayList<>();
		Map<LocalDate, Integer> perDay = new HashMap<>();
		Map<String, Integer> repeats = new HashMap<>();
		for (StatementLine line : statement.lines()) {
			String content = String.join("\n", companyId, statement.bank(), statement.accountNumber(), line.toString());
			// Two rows with the same content in one statement are two transactions.
			String id = sha256(content + "\n" + repeats.merge(content, 1, Integer::sum));
			Description description = Description.of(line.description());
			transactions.add(new BankTransaction(id, companyId, List.of(), line.date(),
					perDay.merge(line.date(), 1, Integer::sum), line.chequeNumber(), line.description(),
					description.type(), description.reference(), description.party(), null, line.debit(),
					line.credit(), line.balance()));
		}
		return transactions;
	}

	private static String sha256(String text) {
		try {
			return HexFormat.of()
				.formatHex(MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8)));
		}
		catch (NoSuchAlgorithmException ex) {
			throw new IllegalStateException(ex);
		}
	}

	Optional<BankStatement> find(String companyId, String id) {
		return statements.findByIdAndCompanyId(id, companyId);
	}

	Page<BankStatement> list(String companyId, Pageable pageable) {
		return statements.findByCompanyId(companyId, pageable);
	}

	Page<BankTransaction> transactions(String companyId, String id, Pageable pageable) {
		return transactions.find(companyId, id, pageable);
	}

	List<BankTransaction> allTransactions(String companyId, String id) {
		return transactions.findAll(companyId, id);
	}

	/** Null removes the name. Empty when the company's statement has no such transaction. */
	Optional<BankTransaction> enterParty(String companyId, String id, String transactionId, String name) {
		return transactions.enterParty(companyId, id, transactionId, name);
	}

	/** Returns false when the company has no such statement. */
	boolean delete(String companyId, String id) {
		// The statement goes last, so that a failure in between can be repaired by deleting it again.
		if (find(companyId, id).isEmpty()) {
			return false;
		}
		transactions.remove(companyId, id);
		return statements.deleteByIdAndCompanyId(id, companyId) > 0;
	}

}
