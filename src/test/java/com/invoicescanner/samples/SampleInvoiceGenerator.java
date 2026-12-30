package com.invoicescanner.samples;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.AffineTransform;
import java.awt.image.BufferedImage;
import java.awt.image.ConvolveOp;
import java.awt.image.Kernel;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import javax.imageio.ImageIO;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.font.PDFont;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts.FontName;
import org.apache.pdfbox.pdmodel.graphics.image.JPEGFactory;
import org.apache.pdfbox.rendering.ImageType;
import org.apache.pdfbox.rendering.PDFRenderer;

/**
 * Regenerates the synthetic invoices in {@code samples/}. All companies and numbers are invented.
 * "Handwriting" is drawn with macOS handwriting fonts plus random jitter, so it is easier to read
 * than real handwriting. The expected values are in {@code samples/expected.json}.
 */
public final class SampleInvoiceGenerator {

	private static final PDFont REGULAR = new PDType1Font(FontName.HELVETICA);
	private static final PDFont BOLD = new PDType1Font(FontName.HELVETICA_BOLD);
	private static final Color INK = new Color(28, 38, 110);

	private record Item(String description, String quantity, String unitPrice, String amount) {
	}

	private record Handwritten(String font, float size, String vendor, String number, String date, String billTo,
			List<Item> items, String subtotal, String taxLabel, String tax, String total) {
	}

	public static void main(String[] args) throws IOException {
		Path out = Path.of(args.length > 0 ? args[0] : "samples");
		Files.createDirectories(out);

		Files.write(out.resolve("digital.pdf"), printed("Northwind Paper Supply Ltd", "NPS-2026-0417", "14 March 2026",
				"13 April 2026", "GBP", List.of(new Item("A4 copy paper, 80 gsm (box)", "12", "18.50", "222.00"),
						new Item("Kraft envelopes C5 (pack of 250)", "4", "21.75", "87.00"),
						new Item("Archive boxes, flat packed", "30", "2.40", "72.00"),
						new Item("Label rolls 50 x 25 mm", "16", "6.15", "98.40"),
						new Item("Next-day delivery", "1", "14.95", "14.95")),
				"494.35", "VAT 20%", "98.87", "593.22"));

		byte[] toScan = printed("Harbour Street Electrical GmbH", "RE-88213", "02.11.2026", "02.12.2026", "EUR",
				List.of(new Item("LED panel 60 x 60, 36 W", "24", "39,90", "957,60"),
						new Item("Cable NYM-J 3x1.5, 100 m", "3", "74,25", "222,75"),
						new Item("Installation, hours", "17,5", "62,00", "1.085,00"),
						new Item("Disposal of old fittings", "1", "85,00", "85,00")),
				"2.350,35", "MwSt 19%", "446,57", "2.796,92");
		scan(toScan, out.resolve("scanned.pdf"));

		handwritten(out.resolve("handwritten.jpg"), new Handwritten("Bradley Hand", 40, "Maple Lane Joinery", "0382",
				"17 Sept 2026", "Mrs. T. Okafor",
				List.of(new Item("Oak shelf, fitted", "3", "145.00", "435.00"),
						new Item("Repair back door", "1", "87.50", "87.50"),
						new Item("Hinges (brass)", "6", "9.25", "55.50")),
				"578.00", "GST 10%", "57.80", "$635.80 AUD"), 11, false);

		handwritten(out.resolve("handwritten-cursive.jpg"), new Handwritten("Savoye LET", 58, "Rosa Delgado Catering",
				"1174", "5 Aug 2026", "Finch & Sons",
				List.of(new Item("Lunch buffet, 40 guests", "40", "16.75", "670.00"),
						new Item("Waiting staff, hours", "9", "24.00", "216.00"),
						new Item("Glass hire", "120", "0.45", "54.00")),
				"940.00", "Sales tax 7%", "65.80", "$1005.80 USD"), 23, false);

		// Invoice number and total are rubbed out: both must come back as null.
		handwritten(out.resolve("handwritten-smudged.jpg"), new Handwritten("Bradley Hand", 40, "Pete's Garden Care",
				"2069", "21 June 2026", "Hillcrest School",
				List.of(new Item("Hedge trimming", "2", "65.00", "130.00"),
						new Item("Lawn mowing", "4", "38.00", "152.00")),
				"282.00", "GST 10%", "28.20", "$310.20 AUD"), 37, true);
	}

	/** A two-page PDF with a text layer: items on page one, totals on page two. */
	private static byte[] printed(String vendor, String number, String date, String due, String currency,
			List<Item> items, String subtotal, String taxLabel, String tax, String total) throws IOException {
		try (PDDocument pdf = new PDDocument(); var bytes = new java.io.ByteArrayOutputStream()) {
			PDPage first = new PDPage(PDRectangle.A4);
			pdf.addPage(first);
			try (PDPageContentStream c = new PDPageContentStream(pdf, first)) {
				text(c, BOLD, 18, 50, 780, vendor);
				text(c, REGULAR, 10, 50, 762, "Unit 7, Example Business Park");
				text(c, BOLD, 24, 420, 780, "INVOICE");
				text(c, REGULAR, 10, 380, 740, "Invoice no:  " + number);
				text(c, REGULAR, 10, 380, 724, "Invoice date:  " + date);
				text(c, REGULAR, 10, 380, 708, "Due date:  " + due);
				text(c, BOLD, 10, 50, 720, "Bill to");
				text(c, REGULAR, 10, 50, 705, "Contoso Example Office, 1 Sample Road");
				float y = 650;
				row(c, BOLD, y, new Item("Description", "Qty", "Unit price", "Amount"));
				line(c, 50, 545, y - 6);
				for (Item item : items) {
					y -= 26;
					row(c, REGULAR, y, item);
				}
				line(c, 50, 545, y - 10);
				text(c, REGULAR, 9, 50, 50, "Page 1 of 2 - continued overleaf");
			}
			PDPage second = new PDPage(PDRectangle.A4);
			pdf.addPage(second);
			try (PDPageContentStream c = new PDPageContentStream(pdf, second)) {
				text(c, REGULAR, 10, 50, 780, vendor + "  -  Invoice " + number + " (continued)");
				text(c, REGULAR, 11, 340, 720, "Subtotal");
				right(c, REGULAR, 11, 545, 720, subtotal);
				text(c, REGULAR, 11, 340, 700, taxLabel);
				right(c, REGULAR, 11, 545, 700, tax);
				line(c, 340, 545, 692);
				text(c, BOLD, 13, 340, 672, "Total " + currency);
				right(c, BOLD, 13, 545, 672, total);
				text(c, REGULAR, 9, 50, 50, "Page 2 of 2");
			}
			pdf.save(bytes);
			return bytes.toByteArray();
		}
	}

	private static void row(PDPageContentStream c, PDFont font, float y, Item item) throws IOException {
		text(c, font, 10, 50, y, item.description());
		right(c, font, 10, 350, y, item.quantity());
		right(c, font, 10, 450, y, item.unitPrice());
		right(c, font, 10, 545, y, item.amount());
	}

	private static void text(PDPageContentStream c, PDFont font, float size, float x, float y, String value)
			throws IOException {
		c.beginText();
		c.setFont(font, size);
		c.newLineAtOffset(x, y);
		c.showText(value);
		c.endText();
	}

	private static void right(PDPageContentStream c, PDFont font, float size, float x, float y, String value)
			throws IOException {
		text(c, font, size, x - font.getStringWidth(value) / 1000 * size, y, value);
	}

	private static void line(PDPageContentStream c, float from, float to, float y) throws IOException {
		c.moveTo(from, y);
		c.lineTo(to, y);
		c.stroke();
	}

	/** Prints the PDF to skewed, noisy, slightly blurred grey pages with no text layer. */
	private static void scan(byte[] source, Path target) throws IOException {
		Random random = new Random(5);
		try (PDDocument in = Loader.loadPDF(source); PDDocument out = new PDDocument()) {
			PDFRenderer renderer = new PDFRenderer(in);
			for (int i = 0; i < in.getNumberOfPages(); i++) {
				BufferedImage page = degrade(renderer.renderImageWithDPI(i, 150, ImageType.RGB), random,
						i == 0 ? 1.1 : -0.8, true);
				PDPage scanned = new PDPage(PDRectangle.A4);
				out.addPage(scanned);
				try (PDPageContentStream c = new PDPageContentStream(out, scanned)) {
					c.drawImage(JPEGFactory.createFromImage(out, page, 0.55f), 0, 0, PDRectangle.A4.getWidth(),
							PDRectangle.A4.getHeight());
				}
			}
			out.save(target.toFile());
		}
	}

	private static BufferedImage degrade(BufferedImage source, Random random, double degrees, boolean grey) {
		int w = source.getWidth();
		int h = source.getHeight();
		BufferedImage result = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
		Graphics2D g = result.createGraphics();
		g.setColor(new Color(244, 242, 236));
		g.fillRect(0, 0, w, h);
		g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
		g.drawImage(source, AffineTransform.getRotateInstance(Math.toRadians(degrees), w / 2.0, h / 2.0), null);
		g.dispose();
		float[] blur = { .05f, .1f, .05f, .1f, .4f, .1f, .05f, .1f, .05f };
		result = new ConvolveOp(new Kernel(3, 3, blur), ConvolveOp.EDGE_NO_OP, null).filter(result, null);
		for (int y = 0; y < h; y++) {
			for (int x = 0; x < w; x++) {
				Color c = new Color(result.getRGB(x, y));
				int noise = (int) (random.nextGaussian() * 9) - 6 * x / w;
				int r = c.getRed(), gr = c.getGreen(), b = c.getBlue();
				if (grey) {
					r = gr = b = (r * 3 + gr * 6 + b) / 10;
				}
				result.setRGB(x, y, new Color(clamp(r + noise), clamp(gr + noise), clamp(b + noise)).getRGB());
			}
		}
		return result;
	}

	private static int clamp(int value) {
		return Math.clamp(value, 0, 255);
	}

	/** A printed invoice pad filled in by "hand". */
	private static void handwritten(Path target, Handwritten invoice, long seed, boolean smudge) throws IOException {
		Font hand = new Font(invoice.font(), Font.PLAIN, 1).deriveFont(invoice.size());
		if (hand.getFamily().equals(Font.DIALOG)) {
			throw new IllegalStateException("Font not installed: " + invoice.font());
		}
		Random random = new Random(seed);
		int w = 1240;
		int h = 1500;
		BufferedImage image = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
		Graphics2D g = image.createGraphics();
		g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
		g.setColor(new Color(253, 250, 240));
		g.fillRect(0, 0, w, h);
		g.setColor(new Color(90, 110, 130));
		g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 46));
		g.drawString("INVOICE", 90, 120);
		g.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 24));
		g.drawString("No.", 860, 120);
		g.drawString("From", 90, 215);
		g.drawString("Date", 780, 215);
		g.drawString("To", 90, 300);
		int[] columns = { 80, 690, 820, 990, 1160 };
		int top = 370;
		int rows = 9;
		int rowHeight = 76;
		String[] headings = { "Description", "Qty", "Price", "Amount" };
		for (int i = 0; i < headings.length; i++) {
			g.drawString(headings[i], columns[i] + 12, top - 12);
		}
		g.setStroke(new BasicStroke(2));
		for (int i = 0; i <= rows; i++) {
			g.drawLine(80, top + i * rowHeight, 1160, top + i * rowHeight);
		}
		for (int x : columns) {
			g.drawLine(x, top, x, top + rows * rowHeight);
		}
		int totals = top + rows * rowHeight;
		g.drawString("Subtotal", 700, totals + 65);
		g.drawString("Tax", 700, totals + 145);
		g.drawString("TOTAL", 700, totals + 225);
		for (int[] l : new int[][] { { 910, 128, 1160 }, { 160, 223, 740 }, { 840, 223, 1160 }, { 130, 308, 740 },
				{ 880, totals + 73, 1160 }, { 880, totals + 153, 1160 }, { 880, totals + 233, 1160 } }) {
			g.drawLine(l[0], l[1], l[2], l[1]);
		}

		g.setFont(hand);
		write(g, random, invoice.number(), 930, 118);
		write(g, random, invoice.vendor(), 180, 213);
		write(g, random, invoice.date(), 860, 213);
		write(g, random, invoice.billTo(), 150, 298);
		int y = top + 55;
		for (Item item : invoice.items()) {
			write(g, random, item.description(), columns[0] + 14, y);
			write(g, random, item.quantity(), columns[1] + 25, y);
			write(g, random, item.unitPrice(), columns[2] + 16, y);
			write(g, random, item.amount(), columns[3] + 16, y);
			y += rowHeight;
		}
		write(g, random, invoice.subtotal(), 900, totals + 63);
		write(g, random, invoice.taxLabel(), 110, totals + 145);
		write(g, random, invoice.tax(), 900, totals + 143);
		write(g, random, invoice.total(), 900, totals + 223);
		if (smudge) {
			smudge(g, random, 915, 78, 170, 46);
			smudge(g, random, 885, totals + 180, 170, 50);
		}
		g.dispose();
		ImageIO.write(degrade(image, random, 1.4, false), "jpg", target.toFile());
	}

	private static void smudge(Graphics2D g, Random random, int x, int y, int w, int h) {
		List<int[]> strokes = new ArrayList<>();
		for (int i = 0; i < 260; i++) {
			strokes.add(new int[] { x + random.nextInt(w), y + random.nextInt(h), x + random.nextInt(w),
					y + random.nextInt(h) });
		}
		g.setStroke(new BasicStroke(5, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
		for (int[] s : strokes) {
			g.setColor(new Color(60, 65, 110, 90));
			g.drawLine(s[0], s[1], s[2], s[3]);
		}
	}

	/** Draws each letter with its own small shift, tilt and size. */
	private static void write(Graphics2D g, Random random, String value, int x, int y) {
		AffineTransform before = g.getTransform();
		double cursor = x;
		double slope = (random.nextDouble() - 0.5) * 0.03;
		for (char letter : value.toCharArray()) {
			int shade = random.nextInt(35);
			g.setColor(new Color(INK.getRed() + shade, INK.getGreen() + shade, INK.getBlue() + shade));
			double scale = 0.93 + random.nextDouble() * 0.14;
			g.translate(cursor, y + (cursor - x) * slope + random.nextGaussian() * 1.8);
			g.rotate(random.nextGaussian() * 0.045);
			g.scale(scale, scale);
			g.drawString(String.valueOf(letter), 0, 0);
			g.setTransform(before);
			cursor += g.getFontMetrics().charWidth(letter) * scale + random.nextGaussian() * 0.7;
		}
	}
}
