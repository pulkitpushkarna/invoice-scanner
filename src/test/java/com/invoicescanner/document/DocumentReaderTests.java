package com.invoicescanner.document;

import java.awt.Color;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import javax.imageio.ImageIO;

import com.invoicescanner.document.InvalidDocumentException.Reason;
import com.invoicescanner.document.InvoiceDocument.ImagePage;
import com.invoicescanner.document.InvoiceDocument.TextPage;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.encryption.AccessPermission;
import org.apache.pdfbox.pdmodel.encryption.StandardProtectionPolicy;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts.FontName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;

class DocumentReaderTests {

	private final DocumentProperties properties = new DocumentProperties(3, 1000);

	private final PageImages images = new PageImages(properties);

	private final DocumentReader reader = new DocumentReader(new PdfReader(properties, images), images);

	@Test
	void readsTheTextLayerOfEveryDigitalPage() throws IOException {
		InvoiceDocument document = reader.read(sample("digital.pdf"));
		assertThat(document.pages()).hasSize(2).allMatch(TextPage.class::isInstance);
		assertThat(((TextPage) document.pages().get(0)).text()).contains("NPS-2026-0417", "Kraft envelopes");
		assertThat(((TextPage) document.pages().get(1)).text()).contains("593.22");
	}

	@Test
	void rendersEveryScannedPage() throws IOException {
		InvoiceDocument document = reader.read(sample("scanned.pdf"));
		assertThat(document.pages()).hasSize(2).allMatch(ImagePage.class::isInstance);
		BufferedImage page = decode(document);
		assertThat(Math.max(page.getWidth(), page.getHeight())).isBetween(999, 1001);
	}

	@Test
	void ignoresAnOcrTextLayerBehindAScan() throws IOException {
		try (PDDocument pdf = Loader.loadPDF(sample("scanned.pdf"))) {
			for (PDPage page : pdf.getPages()) {
				try (var content = new PDPageContentStream(pdf, page, PDPageContentStream.AppendMode.PREPEND, true)) {
					content.beginText();
					content.setFont(new PDType1Font(FontName.HELVETICA), 8);
					content.newLineAtOffset(40, 700);
					content.showText("Unreliable OCR text that is much longer than the minimum for a digital page");
					content.endText();
				}
			}
			assertThat(reader.read(save(pdf)).pages()).allMatch(ImagePage.class::isInstance);
		}
	}

	@Test
	void shrinksLargeImagesAndKeepsSmallOnes() throws IOException {
		assertThat(decode(reader.read(image(2000, 500, "png")))).extracting(BufferedImage::getWidth,
				BufferedImage::getHeight).containsExactly(1000, 250);
		assertThat(decode(reader.read(image(300, 200, "png")))).extracting(BufferedImage::getWidth,
				BufferedImage::getHeight).containsExactly(300, 200);
	}

	@Test
	void turnsSidewaysPhotosAndOffersTheOtherWayUp() throws IOException {
		BufferedImage upright = ImageIO.read(Path.of("samples", "handwritten.jpg").toFile());
		assertThat(reader.read(sample("handwritten.jpg")).retries()).hasSize(1);
		BufferedImage sideways = new BufferedImage(upright.getHeight(), upright.getWidth(), BufferedImage.TYPE_INT_RGB);
		for (int y = 0; y < upright.getHeight(); y++) {
			for (int x = 0; x < upright.getWidth(); x++) {
				sideways.setRGB(y, upright.getWidth() - 1 - x, upright.getRGB(x, y));
			}
		}
		var out = new ByteArrayOutputStream();
		ImageIO.write(sideways, "png", out);
		InvoiceDocument document = reader.read(out.toByteArray());
		assertThat(document.retries()).hasSize(2);
		assertThat(decode(document.retries().getFirst().get()).getHeight()).isBetween(1332, 1334);
		BufferedImage turned = decode(document);
		BufferedImage expected = decode(reader.read(sample("handwritten.jpg")));
		assertThat(turned.getWidth()).isEqualTo(expected.getWidth());
		long difference = 0;
		for (int y = 0; y < turned.getHeight(); y += 5) {
			for (int x = 0; x < turned.getWidth(); x += 5) {
				difference += Math.abs((turned.getRGB(x, y) & 0xff) - (expected.getRGB(x, y) & 0xff));
			}
		}
		assertThat(difference / (turned.getWidth() / 5 * (turned.getHeight() / 5))).isLessThan(6);
	}

	/** The marker is the red corner of the stored image; each orientation moves it to a known corner. */
	@ParameterizedTest
	@ValueSource(ints = { 1, 2, 3, 4, 5, 6, 7, 8 })
	void turnsPhotosUpright(int orientation) throws IOException {
		BufferedImage upright = decode(reader.read(withOrientation(image(400, 200, "jpg"), orientation)));
		boolean sideways = orientation >= 5;
		assertThat(upright.getWidth()).isEqualTo(sideways ? 200 : 400);
		boolean right = orientation == 2 || orientation == 3 || orientation == 6 || orientation == 7;
		boolean bottom = orientation == 3 || orientation == 4 || orientation == 7 || orientation == 8;
		Color corner = new Color(upright.getRGB(right ? upright.getWidth() - 15 : 15,
				bottom ? upright.getHeight() - 15 : 15));
		assertThat(corner.getRed()).isGreaterThan(200);
		assertThat(corner.getGreen()).isLessThan(80);
	}

	@Test
	void rejectsFilesItCannotRead() throws IOException {
		assertRejected(new byte[0], Reason.EMPTY);
		assertRejected("GIF89a".getBytes(), Reason.UNSUPPORTED_TYPE);
		assertRejected("%PDF-1.7 broken".getBytes(), Reason.UNREADABLE);
		assertRejected(new byte[] { (byte) 0xff, (byte) 0xd8, (byte) 0xff, 0, 1, 2 }, Reason.UNREADABLE);
	}

	@Test
	void rejectsTooManyPagesAndLockedPdfs() throws IOException {
		try (PDDocument pdf = new PDDocument()) {
			for (int i = 0; i < 4; i++) {
				pdf.addPage(new PDPage());
			}
			assertRejected(save(pdf), Reason.UNREADABLE);
		}
		try (PDDocument pdf = new PDDocument()) {
			pdf.addPage(new PDPage());
			pdf.protect(new StandardProtectionPolicy("owner", "user", new AccessPermission()));
			assertRejected(save(pdf), Reason.UNREADABLE);
		}
	}

	private void assertRejected(byte[] content, Reason reason) {
		assertThatExceptionOfType(InvalidDocumentException.class).isThrownBy(() -> reader.read(content))
			.satisfies(ex -> assertThat(ex.reason()).isEqualTo(reason));
	}

	private static BufferedImage decode(InvoiceDocument document) throws IOException {
		return ImageIO.read(new ByteArrayInputStream(((ImagePage) document.pages().getFirst()).png()));
	}

	private static byte[] image(int width, int height, String format) throws IOException {
		BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
		var graphics = image.createGraphics();
		graphics.setColor(Color.WHITE);
		graphics.fillRect(0, 0, width, height);
		graphics.setColor(Color.RED);
		graphics.fillRect(0, 0, 40, 40);
		graphics.dispose();
		var out = new ByteArrayOutputStream();
		ImageIO.write(image, format, out);
		return out.toByteArray();
	}

	/** Inserts an EXIF segment that holds only the orientation tag. */
	private static byte[] withOrientation(byte[] jpeg, int orientation) throws IOException {
		var out = new ByteArrayOutputStream();
		out.write(jpeg, 0, 2);
		out.write(new byte[] { (byte) 0xff, (byte) 0xe1, 0, 34, 'E', 'x', 'i', 'f', 0, 0, 'M', 'M', 0, 42, 0, 0, 0, 8, 0,
				1, 1, 0x12, 0, 3, 0, 0, 0, 1, 0, (byte) orientation, 0, 0, 0, 0, 0, 0 });
		out.write(jpeg, 2, jpeg.length - 2);
		return out.toByteArray();
	}

	private static byte[] save(PDDocument pdf) throws IOException {
		var out = new ByteArrayOutputStream();
		pdf.save(out);
		return out.toByteArray();
	}

	private static byte[] sample(String name) throws IOException {
		return Files.readAllBytes(Path.of("samples", name));
	}

}
