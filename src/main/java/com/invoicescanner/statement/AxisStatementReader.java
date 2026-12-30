package com.invoicescanner.statement;

import java.io.IOException;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.format.ResolverStyle;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.Predicate;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import com.invoicescanner.document.InvalidDocumentException;
import com.invoicescanner.document.InvalidDocumentException.Reason;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.encryption.InvalidPasswordException;
import org.apache.pdfbox.text.PDFTextStripper;
import org.apache.pdfbox.text.TextPosition;

import org.springframework.stereotype.Component;

/**
 * Reads the PDF statements of Axis Bank from the position of their text, without a model. A row's
 * date, cheque number and amounts are on the last line of its description.
 */
@Component
class AxisStatementReader {

	private static final int MAX_PAGES = 300;

	private static final byte[] PDF = { '%', 'P', 'D', 'F', '-' };

	private static final Pattern TITLE = Pattern.compile("Statement of Axis Account No: ?(\\d+) for the period "
			+ "\\(From: ?(\\d\\d-\\d\\d-\\d{4}) To: ?(\\d\\d-\\d\\d-\\d{4})\\)");

	private static final Pattern CURRENCY = Pattern.compile("Currency: ?([A-Z]{3})");

	private static final Pattern DATE = Pattern.compile("\\d\\d-\\d\\d-\\d{4}");

	private static final Pattern AMOUNT = Pattern.compile("-?[\\d,]+\\.\\d\\d");

	private static final DateTimeFormatter DATE_FORMAT = DateTimeFormatter.ofPattern("dd-MM-uuuu")
		.withResolverStyle(ResolverStyle.STRICT);

	/** Where the columns begin, in points from the left. */
	private static final float CHEQUE = 88;

	private static final float DESCRIPTION = 130;

	private static final float AMOUNTS = 325;

	private static final float BRANCH = 535;

	/** Amounts are right-aligned, so their right edge tells the column. */
	private static final float DEBIT_END = 410;

	private static final float CREDIT_END = 465;

	/**
	 * Where the bank breaks a description that has no space to break at. A word that happens to end
	 * right here loses the space after it, as the PDF does not tell the two cases apart.
	 */
	private static final float DESCRIPTION_END = 316.4f;

	ParsedStatement read(byte[] content) {
		if (content.length == 0) {
			throw new InvalidDocumentException(Reason.EMPTY, "The uploaded file is empty");
		}
		for (int i = 0; i < PDF.length; i++) {
			if (i >= content.length || content[i] != PDF[i]) {
				throw new InvalidDocumentException(Reason.UNSUPPORTED_TYPE, "Only PDF bank statements are supported");
			}
		}
		try (PDDocument pdf = Loader.loadPDF(content)) {
			if (pdf.getNumberOfPages() > MAX_PAGES) {
				throw new InvalidDocumentException(Reason.UNREADABLE,
						"The PDF has " + pdf.getNumberOfPages() + " pages; the limit is " + MAX_PAGES);
			}
			return parse(Glyphs.linesOf(pdf));
		}
		catch (InvalidPasswordException ex) {
			throw new InvalidDocumentException(Reason.UNREADABLE,
					"The PDF is password protected. Save a copy without a password and upload that.", ex);
		}
		catch (IOException ex) {
			throw new InvalidDocumentException(Reason.UNREADABLE, "The PDF could not be read", ex);
		}
	}

	private static ParsedStatement parse(List<Line> lines) {
		int start = 0;
		Matcher title = null;
		String currency = null;
		for (; start < lines.size() && title == null; start++) {
			String text = lines.get(start).text();
			Matcher matcher = TITLE.matcher(text);
			title = matcher.find() ? matcher : null;
			Matcher money = CURRENCY.matcher(text);
			currency = money.find() ? money.group(1) : currency;
		}
		if (title == null) {
			throw new InvalidDocumentException(Reason.UNREADABLE,
					"This does not look like an Axis Bank statement. Only PDF statements downloaded from Axis Bank "
							+ "can be read so far, not scans or photos.");
		}
		// The bank's logo is an image, so the account holder comes first.
		String holder = start > 1 ? lines.getFirst().text() : null;

		BigDecimal opening = null;
		BigDecimal closing = null;
		BigDecimal totalDebit = null;
		BigDecimal totalCredit = null;
		List<StatementLine> rows = new ArrayList<>();
		List<Line> description = new ArrayList<>();
		for (Line line : lines.subList(start, lines.size())) {
			String label = line.between(DESCRIPTION, AMOUNTS).text();
			String date = line.between(0, CHEQUE).text();
			Amounts amounts = Amounts.of(line);
			if (label.equals("OPENING BALANCE")) {
				opening = amounts.balance();
				description.clear();
			}
			else if (label.equals("TRANSACTION TOTAL")) {
				totalDebit = amounts.debit();
				totalCredit = amounts.credit();
			}
			else if (label.equals("CLOSING BALANCE")) {
				closing = amounts.balance();
				break;
			}
			else if (DATE.matcher(date).matches()) {
				description.add(line.between(DESCRIPTION, AMOUNTS));
				String cheque = line.between(CHEQUE, DESCRIPTION).text();
				rows.add(new StatementLine(date(date), cheque.isEmpty() ? null : cheque, join(description),
						amounts.debit(), amounts.credit(), amounts.balance()));
				description.clear();
			}
			else if (!label.isEmpty() && date.isEmpty()) {
				description.add(line.between(DESCRIPTION, AMOUNTS));
			}
		}
		return new ParsedStatement("Axis Bank", holder, title.group(1), currency, date(title.group(2)),
				date(title.group(3)), opening, closing, totalDebit, totalCredit, List.copyOf(rows));
	}

	private static LocalDate date(String text) {
		try {
			return LocalDate.parse(text, DATE_FORMAT);
		}
		catch (DateTimeParseException ex) {
			throw new InvalidDocumentException(Reason.UNREADABLE, "The statement has an invalid date: " + text, ex);
		}
	}

	/** Puts a wrapped description together again, with a space only where the bank broke it at a space. */
	private static String join(List<Line> parts) {
		StringBuilder text = new StringBuilder();
		Line before = null;
		for (Line part : parts) {
			if (part.glyphs().isEmpty()) {
				continue;
			}
			if (before != null && !before.text().endsWith("-") && !before.isFullBefore(part)) {
				text.append(' ');
			}
			text.append(part.text());
			before = part;
		}
		return text.toString();
	}

	private record Amounts(BigDecimal debit, BigDecimal credit, BigDecimal balance) {

		static Amounts of(Line line) {
			return new Amounts(amount(line, end -> end < DEBIT_END),
					amount(line, end -> end >= DEBIT_END && end < CREDIT_END), amount(line, end -> end >= CREDIT_END));
		}

		private static BigDecimal amount(Line line, Predicate<Float> column) {
			for (Line word : line.between(AMOUNTS, BRANCH).words()) {
				if (column.test(word.end()) && AMOUNT.matcher(word.text()).matches()) {
					return new BigDecimal(word.text().replace(",", ""));
				}
			}
			return null;
		}

	}

	private record Glyph(float x, float y, float width, String text) {
	}

	/** Glyphs that share a baseline, from left to right. */
	private record Line(List<Glyph> glyphs) {

		private static final float SPACE = 1;

		Line between(float from, float to) {
			return new Line(glyphs.stream().filter(glyph -> glyph.x() >= from && glyph.x() < to).toList());
		}

		float end() {
			return glyphs.getLast().x() + glyphs.getLast().width();
		}

		List<Line> words() {
			List<Line> words = new ArrayList<>();
			List<Glyph> word = new ArrayList<>();
			for (Glyph glyph : glyphs) {
				boolean blank = glyph.text().isBlank();
				if (!word.isEmpty()
						&& (blank || glyph.x() - word.getLast().x() - word.getLast().width() > SPACE)) {
					words.add(new Line(List.copyOf(word)));
					word.clear();
				}
				if (!blank) {
					word.add(glyph);
				}
			}
			if (!word.isEmpty()) {
				words.add(new Line(List.copyOf(word)));
			}
			return words;
		}

		String text() {
			StringBuilder text = new StringBuilder();
			for (Line word : words()) {
				text.append(text.isEmpty() ? "" : " ");
				word.glyphs().forEach(glyph -> text.append(glyph.text()));
			}
			return text.toString();
		}

		/** True if this line is a single word that was cut because the next character did not fit. */
		boolean isFullBefore(Line next) {
			return words().size() == 1 && end() + next.glyphs().getFirst().width() > DESCRIPTION_END;
		}

	}

	private static final class Glyphs extends PDFTextStripper {

		private static final float SAME_LINE = 2;

		private final List<Glyph> page = new ArrayList<>();

		static List<Line> linesOf(PDDocument pdf) throws IOException {
			List<Line> lines = new ArrayList<>();
			for (int number = 1; number <= pdf.getNumberOfPages(); number++) {
				Glyphs glyphs = new Glyphs();
				glyphs.setStartPage(number);
				glyphs.setEndPage(number);
				glyphs.getText(pdf);
				glyphs.addTo(lines);
			}
			return lines;
		}

		@Override
		protected void processTextPosition(TextPosition text) {
			page.add(new Glyph(text.getXDirAdj(), text.getYDirAdj(), text.getWidthDirAdj(), text.getUnicode()));
		}

		private void addTo(List<Line> lines) {
			page.sort(Comparator.comparing(Glyph::y));
			List<Glyph> line = new ArrayList<>();
			for (Glyph glyph : page) {
				if (!line.isEmpty() && glyph.y() - line.getFirst().y() > SAME_LINE) {
					lines.add(sorted(line));
					line.clear();
				}
				line.add(glyph);
			}
			if (!line.isEmpty()) {
				lines.add(sorted(line));
			}
			lines.removeIf(found -> found.text().isEmpty());
		}

		private static Line sorted(List<Glyph> glyphs) {
			return new Line(glyphs.stream().sorted(Comparator.comparing(Glyph::x)).toList());
		}

	}

}
