package com.invoicescanner.statement;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.font.PDFont;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts.FontName;

/** Draws an invented statement with the columns of an Axis Bank PDF. */
public final class StatementPdf {

	private static final PDFont FONT = new PDType1Font(FontName.TIMES_ROMAN);

	private static final float SIZE = 9;

	private record Text(float x, float y, String text) {
	}

	private final List<List<Text>> pages = new ArrayList<>(List.of(new ArrayList<>()));

	private float y = 40;

	public StatementPdf(String from, String to) {
		at(36, "ACME TRADERS");
		next();
		at(36, "Joint Holder:- -");
		next();
		at(36, "Currency: INR");
		next();
		at(105, "Statement of Axis Account No: 900000000001234 for the period (From: " + from + " To: " + to + ")");
		next();
		at(40, "Tran Date");
		at(92, "Chq No");
		at(203, "Particulars");
		next();
	}

	public StatementPdf opening(String balance) {
		return summary("OPENING BALANCE", null, null, balance);
	}

	public StatementPdf totals(String debit, String credit, String closing) {
		return summary("TRANSACTION TOTAL", debit, credit, null).summary("CLOSING BALANCE", null, null, closing);
	}

	private StatementPdf summary(String label, String debit, String credit, String balance) {
		at(132.1f, label);
		amounts(debit, credit, balance);
		next();
		return this;
	}

	/** The other cells are on the last line of the description, as the bank prints them. */
	public StatementPdf row(String date, String cheque, String debit, String credit, String balance,
			String... description) {
		for (int i = 0; i < description.length; i++) {
			at(132.1f, description[i]);
			if (i < description.length - 1) {
				y += 9;
			}
		}
		at(38.5f, date);
		if (cheque != null) {
			at(95, cheque);
		}
		amounts(debit, credit, balance);
		at(537, "3207");
		next();
		return this;
	}

	public StatementPdf newPage() {
		pages.add(new ArrayList<>());
		y = 40;
		return this;
	}

	private void amounts(String debit, String credit, String balance) {
		endingAt(379.2f, debit);
		endingAt(441.9f, credit);
		endingAt(530.9f, balance);
	}

	private void endingAt(float right, String text) {
		if (text != null) {
			at(right - width(text), text);
		}
	}

	private static float width(String text) {
		try {
			return FONT.getStringWidth(text) / 1000 * SIZE;
		}
		catch (IOException ex) {
			throw new IllegalStateException(ex);
		}
	}

	private void at(float x, String text) {
		pages.getLast().add(new Text(x, y, text));
	}

	private void next() {
		y += 13;
	}

	public byte[] bytes() throws IOException {
		try (PDDocument pdf = new PDDocument(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
			for (List<Text> texts : pages) {
				PDPage page = new PDPage(PDRectangle.A4);
				pdf.addPage(page);
				try (PDPageContentStream content = new PDPageContentStream(pdf, page)) {
					for (Text text : texts) {
						content.beginText();
						content.setFont(FONT, SIZE);
						content.newLineAtOffset(text.x(), PDRectangle.A4.getHeight() - text.y());
						content.showText(text.text());
						content.endText();
					}
				}
			}
			pdf.save(out);
			return out.toByteArray();
		}
	}

}
