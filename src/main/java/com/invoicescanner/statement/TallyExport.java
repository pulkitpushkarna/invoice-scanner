package com.invoicescanner.statement;

import java.math.BigDecimal;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeSet;

import com.invoicescanner.tally.TallyFormat;
import com.invoicescanner.tally.TallyLedger;
import com.invoicescanner.tally.TallyText;
import com.invoicescanner.tally.TallyVoucher;

/**
 * Turns bank transactions into ledgers and vouchers for TallyPrime: money out becomes a Payment and
 * money in a Receipt, each between the bank's ledger and that of the other party.
 */
final class TallyExport {

	/** A group that every Tally company has, for entries that still have to be sorted out. */
	private static final String GROUP = "Suspense A/c";

	private final String bankLedger;

	private final String suspenseLedger;

	private final boolean byName;

	/** The spelling to use for each name, as the bank prints the same name in several ways. */
	private final Map<String, String> spellings = new HashMap<>();

	/**
	 * @param all every transaction of the statement, so that exporting part of it gives the same names
	 * @param byName whether each name gets its own ledger, or everything goes to the suspense ledger
	 */
	TallyExport(String bankLedger, String suspenseLedger, boolean byName, Collection<BankTransaction> all) {
		this.bankLedger = TallyText.clean(bankLedger);
		this.suspenseLedger = TallyText.clean(suspenseLedger);
		this.byName = byName;
		for (BankTransaction transaction : all) {
			String name = name(transaction);
			if (name != null) {
				spellings.merge(key(name), name, TallyExport::clearer);
			}
		}
	}

	/** Does not contain the bank's own ledger, which has to exist in Tally already. */
	byte[] ledgers(List<BankTransaction> transactions, TallyFormat format) {
		TreeSet<String> names = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
		transactions.forEach(transaction -> names.add(ledger(transaction)));
		return format.ledgers(names.stream().map(name -> new TallyLedger(name, GROUP)).toList());
	}

	byte[] vouchers(List<BankTransaction> transactions, TallyFormat format) {
		return format.vouchers(transactions.stream().map(this::voucher).toList());
	}

	private TallyVoucher voucher(BankTransaction transaction) {
		boolean payment = transaction.debit() != null;
		BigDecimal amount = (payment ? transaction.debit() : transaction.credit()).setScale(2);
		String narration = transaction.chequeNumber() == null ? transaction.description()
				: transaction.description() + " (cheque no. " + transaction.chequeNumber() + ")";
		String party = ledger(transaction);
		return new TallyVoucher(transaction.date(), payment ? "Payment" : "Receipt", null, null, narration, party, null,
				List.of(new TallyVoucher.Line(party, amount, payment),
						new TallyVoucher.Line(bankLedger, amount, !payment)));
	}

	private String ledger(BankTransaction transaction) {
		String name = name(transaction);
		// A payment between the bank's ledger and itself would be no entry at all.
		if (!byName || name == null || key(name).equals(key(bankLedger))) {
			return suspenseLedger;
		}
		return spellings.get(key(name));
	}

	private static String name(BankTransaction transaction) {
		String name = transaction.party() == null ? transaction.enteredParty() : transaction.party();
		return name == null || key(name).isEmpty() ? null : TallyText.clean(name);
	}

	/** The same for "KrishnaTradingCo" and "KRISHNA TRADING CO.". */
	private static String key(String name) {
		return name.replaceAll("[^\\p{L}\\p{M}\\p{N}]", "").toLowerCase(Locale.ROOT);
	}

	/** The spelling with the most spaces. The order decides a tie, so that the result is always the same. */
	private static String clearer(String a, String b) {
		long difference = a.chars().filter(Character::isWhitespace).count()
				- b.chars().filter(Character::isWhitespace).count();
		return difference > 0 || (difference == 0 && a.compareTo(b) <= 0) ? a : b;
	}

}
