package com.invoicescanner.statement;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * What Axis Bank's description of a transaction says. The reference and the other party are null when
 * they are not printed. The bank often cuts names short.
 */
record Description(TransactionType type, String reference, String party) {

	private static final Pattern AUTO_DEBIT = Pattern.compile("ACH-DR-(?:TP )?(?:ACH )?([^-]+)-(.*)");

	private static final Pattern CHEQUE_PAID = Pattern.compile("BRN-CLG-CHQ PAID TO ([^/]+)/.*");

	private static final Pattern LONG_NUMBER = Pattern.compile("\\d{6,}");

	private static final Pattern CARD_REFERENCE = Pattern.compile("Ref#(\\w+)");

	static Description of(String text) {
		Matcher debit = AUTO_DEBIT.matcher(text);
		if (debit.matches()) {
			return new Description(TransactionType.AUTO_DEBIT, first(LONG_NUMBER, debit.group(2)),
					name(debit.group(1)));
		}
		Matcher paid = CHEQUE_PAID.matcher(text);
		if (paid.matches()) {
			return new Description(TransactionType.CHEQUE, null, name(paid.group(1)));
		}
		if (text.startsWith("BRN-OW RTN CLG")) {
			return new Description(TransactionType.CHEQUE_RETURN, first(LONG_NUMBER, text), null);
		}
		if (text.startsWith("CreditCard Payment")) {
			Matcher reference = CARD_REFERENCE.matcher(text);
			return new Description(TransactionType.CARD_PAYMENT, reference.find() ? reference.group(1) : null, null);
		}
		List<String> parts = new ArrayList<>(Arrays.stream(text.split("/", -1)).map(String::strip).toList());
		String mode = parts.removeFirst().toUpperCase(Locale.ROOT);
		if (parts.isEmpty()) {
			return new Description(isCharge(text) ? TransactionType.CHARGE : TransactionType.OTHER, null, null);
		}
		return switch (mode) {
			case "NEFT", "RTGS", "IMPS", "UPI" -> electronic(TransactionType.valueOf(mode), parts);
			case "CLG" -> cheque(parts);
			// The branch may come first: TRF/3207/NAME/trf.
			case "TRF" -> new Description(TransactionType.TRANSFER, null,
					name(parts.size() > 1 && isNumber(parts.getFirst()) ? parts.get(1) : parts.getFirst()));
			case "MOB", "INB" -> new Description(TransactionType.TRANSFER, null,
					parts.size() > 1 ? name(parts.get(1)) : null);
			default -> new Description(isCharge(text) ? TransactionType.CHARGE : TransactionType.OTHER, null, null);
		};
	}

	/** RTGS/REFERENCE/NAME/BANK, where the reference may follow a channel (SK, MB, P2A) and precede a branch. */
	private static Description electronic(TransactionType type, List<String> parts) {
		for (int i = 0; i < parts.size(); i++) {
			if (LONG_NUMBER.matcher(parts.get(i)).find()) {
				int next = i + 1;
				if (next < parts.size() && isNumber(parts.get(next))) {
					next++;
				}
				return new Description(type, parts.get(i), next < parts.size() ? name(parts.get(next)) : null);
			}
		}
		return new Description(type, null, null);
	}

	/** Paid: Clg/NAME/BANK. Received: CLG/NUMBER/DATE/BANK/NAME, or Clg/NUMBER/BANK/DATE/ without a name. */
	private static Description cheque(List<String> parts) {
		if (!isNumber(parts.getFirst())) {
			return new Description(TransactionType.CHEQUE, null, name(parts.getFirst()));
		}
		boolean named = parts.size() > 3 && isNumber(parts.get(1));
		return new Description(TransactionType.CHEQUE, parts.getFirst(), named ? name(parts.get(3)) : null);
	}

	private static boolean isNumber(String text) {
		return !text.isEmpty() && text.chars().allMatch(Character::isDigit);
	}

	private static boolean isCharge(String text) {
		String lower = text.toLowerCase(Locale.ROOT);
		return lower.contains("chrg") || lower.contains("charge");
	}

	private static String first(Pattern pattern, String text) {
		Matcher matcher = pattern.matcher(text);
		return matcher.find() ? matcher.group() : null;
	}

	/** Null for an empty field, an account number and the like. */
	private static String name(String text) {
		String name = text.replaceAll("[\\s.]+$", "").strip();
		return name.chars().filter(Character::isLetter).count() < 2 ? null : name;
	}

}
