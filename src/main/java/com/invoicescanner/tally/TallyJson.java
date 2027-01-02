package com.invoicescanner.tally;

import java.time.format.DateTimeFormatter;
import java.util.Collection;
import java.util.List;

import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

/** Tally's own JSON structure, which it calls JSONEx. It has the same fields as the XML, in lower case. */
class TallyJson implements TallyFormat.Writer {

	private static final JsonMapper MAPPER = new JsonMapper();

	@Override
	public byte[] ledgers(Collection<TallyLedger> ledgers) {
		ObjectNode root = root("svMstImportFormat");
		ArrayNode messages = root.putArray("tallymessage");
		for (TallyLedger ledger : ledgers) {
			ObjectNode message = messages.addObject();
			message.putObject("metadata").put("type", "Ledger").put("action", "Create").put("name", ledger.name());
			message.put("name", ledger.name()).put("parent", ledger.group());
		}
		return MAPPER.writeValueAsBytes(root);
	}

	@Override
	public byte[] vouchers(List<TallyVoucher> vouchers) {
		ObjectNode root = root("svVchImportFormat");
		ArrayNode messages = root.putArray("tallymessage");
		for (TallyVoucher voucher : vouchers) {
			ObjectNode message = messages.addObject();
			message.putObject("metadata")
				.put("type", "Voucher")
				.put("vchtype", voucher.type())
				.put("action", "Create")
				.put("objview", "Accounting Voucher View");
			message.put("date", voucher.date().format(DateTimeFormatter.BASIC_ISO_DATE))
				.put("narration", voucher.narration())
				.put("vouchertypename", voucher.type())
				.put("partyledgername", voucher.party())
				.put("persistedview", "Accounting Voucher View");
			if (voucher.number() != null) {
				message.put("vouchernumber", voucher.number());
			}
			if (voucher.reference() != null) {
				message.put("reference", voucher.reference())
					.put("referencedate", voucher.date().format(DateTimeFormatter.BASIC_ISO_DATE));
			}
			if (voucher.partyGstin() != null) {
				message.put("partygstin", voucher.partyGstin());
			}
			ArrayNode lines = message.putArray("allledgerentries");
			for (TallyVoucher.Line line : voucher.lines()) {
				lines.addObject()
					.put("ledgername", line.ledger())
					.put("isdeemedpositive", line.debit())
					.put("amount", line.signedAmount());
			}
		}
		return MAPPER.writeValueAsBytes(root);
	}

	private static ObjectNode root(String formatVariable) {
		ObjectNode root = MAPPER.createObjectNode();
		root.putArray("static_variables").addObject().put("name", formatVariable).put("value", "jsonex");
		return root;
	}

}
