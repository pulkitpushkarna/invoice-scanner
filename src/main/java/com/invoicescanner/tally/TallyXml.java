package com.invoicescanner.tally;

import java.io.ByteArrayOutputStream;
import java.time.format.DateTimeFormatter;
import java.util.Collection;
import java.util.List;

import javax.xml.stream.XMLOutputFactory;
import javax.xml.stream.XMLStreamException;
import javax.xml.stream.XMLStreamWriter;

class TallyXml implements TallyFormat.Writer {

	@Override
	public byte[] ledgers(Collection<TallyLedger> ledgers) {
		return write("All Masters", xml -> {
			for (TallyLedger ledger : ledgers) {
				xml.writeStartElement("TALLYMESSAGE");
				xml.writeStartElement("LEDGER");
				xml.writeAttribute("NAME", ledger.name());
				xml.writeAttribute("ACTION", "Create");
				element(xml, "NAME", ledger.name());
				element(xml, "PARENT", ledger.group());
				xml.writeEndElement();
				xml.writeEndElement();
			}
		});
	}

	@Override
	public byte[] vouchers(List<TallyVoucher> vouchers) {
		return write("Vouchers", xml -> {
			for (TallyVoucher voucher : vouchers) {
				voucher(xml, voucher);
			}
		});
	}

	private static void voucher(XMLStreamWriter xml, TallyVoucher voucher) throws XMLStreamException {
		xml.writeStartElement("TALLYMESSAGE");
		xml.writeStartElement("VOUCHER");
		xml.writeAttribute("VCHTYPE", voucher.type());
		xml.writeAttribute("ACTION", "Create");
		xml.writeAttribute("OBJVIEW", "Accounting Voucher View");
		element(xml, "DATE", voucher.date().format(DateTimeFormatter.BASIC_ISO_DATE));
		element(xml, "NARRATION", voucher.narration());
		element(xml, "VOUCHERTYPENAME", voucher.type());
		if (voucher.number() != null) {
			element(xml, "VOUCHERNUMBER", voucher.number());
		}
		if (voucher.reference() != null) {
			element(xml, "REFERENCE", voucher.reference());
			element(xml, "REFERENCEDATE", voucher.date().format(DateTimeFormatter.BASIC_ISO_DATE));
		}
		if (voucher.partyGstin() != null) {
			element(xml, "PARTYGSTIN", voucher.partyGstin());
		}
		element(xml, "PARTYLEDGERNAME", voucher.party());
		element(xml, "PERSISTEDVIEW", "Accounting Voucher View");
		for (TallyVoucher.Line line : voucher.lines()) {
			xml.writeStartElement("ALLLEDGERENTRIES.LIST");
			element(xml, "LEDGERNAME", line.ledger());
			element(xml, "ISDEEMEDPOSITIVE", line.debit() ? "Yes" : "No");
			element(xml, "AMOUNT", line.signedAmount());
			xml.writeEndElement();
		}
		xml.writeEndElement();
		xml.writeEndElement();
	}

	private interface Content {

		void write(XMLStreamWriter xml) throws XMLStreamException;

	}

	private static byte[] write(String report, Content content) {
		ByteArrayOutputStream bytes = new ByteArrayOutputStream();
		try {
			XMLStreamWriter xml = XMLOutputFactory.newFactory().createXMLStreamWriter(bytes, "UTF-8");
			xml.writeStartDocument("UTF-8", "1.0");
			xml.writeStartElement("ENVELOPE");
			xml.writeStartElement("HEADER");
			element(xml, "TALLYREQUEST", "Import Data");
			xml.writeEndElement();
			xml.writeStartElement("BODY");
			xml.writeStartElement("IMPORTDATA");
			xml.writeStartElement("REQUESTDESC");
			element(xml, "REPORTNAME", report);
			xml.writeEndElement();
			xml.writeStartElement("REQUESTDATA");
			content.write(xml);
			xml.writeEndDocument();
			xml.close();
		}
		catch (XMLStreamException ex) {
			throw new IllegalStateException(ex);
		}
		return bytes.toByteArray();
	}

	private static void element(XMLStreamWriter xml, String name, String text) throws XMLStreamException {
		xml.writeStartElement(name);
		xml.writeCharacters(text);
		xml.writeEndElement();
	}

}
