package com.invoicescanner.document;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

import com.invoicescanner.document.InvalidDocumentException.Reason;
import com.invoicescanner.document.InvoiceDocument.ImagePage;
import com.invoicescanner.document.InvoiceDocument.Page;
import com.invoicescanner.document.InvoiceDocument.TextPage;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.encryption.InvalidPasswordException;
import org.apache.pdfbox.rendering.ImageType;
import org.apache.pdfbox.rendering.PDFRenderer;
import org.apache.pdfbox.text.PDFTextStripper;

import org.springframework.stereotype.Component;

/** Renders every page as an image, and adds the page's text layer when it can be trusted. */
@Component
class PdfReader {

	/** Fewer letters and digits than this is a stamp or page number, not an invoice page. */
	private static final int MIN_TEXT_CHARACTERS = 40;

	/** An image covering more of the page than this is taken to be a scan. */
	private static final double SCAN_COVERAGE = 0.5;

	private final DocumentProperties properties;

	private final PageImages images;

	PdfReader(DocumentProperties properties, PageImages images) {
		this.properties = properties;
		this.images = images;
	}

	InvoiceDocument read(byte[] content) {
		try (PDDocument pdf = Loader.loadPDF(content)) {
			int count = pdf.getNumberOfPages();
			if (count == 0) {
				throw new InvalidDocumentException(Reason.UNREADABLE, "The PDF has no pages");
			}
			if (count > properties.maxPages()) {
				throw new InvalidDocumentException(Reason.UNREADABLE,
						"The PDF has " + count + " pages; the limit is " + properties.maxPages());
			}
			PDFRenderer renderer = new PDFRenderer(pdf);
			List<Page> pages = new ArrayList<>(count);
			for (int i = 0; i < count; i++) {
				String text = text(pdf, i);
				byte[] png = images.png(render(renderer, pdf.getPage(i), i));
				pages.add(isDigital(pdf.getPage(i), text) ? new TextPage(text, png) : new ImagePage(png));
			}
			return new InvoiceDocument(pages);
		}
		catch (InvalidPasswordException ex) {
			throw new InvalidDocumentException(Reason.UNREADABLE, "The PDF is password protected", ex);
		}
		catch (IOException ex) {
			throw new InvalidDocumentException(Reason.UNREADABLE, "The PDF could not be read", ex);
		}
	}

	private static String text(PDDocument pdf, int index) throws IOException {
		PDFTextStripper stripper = new PDFTextStripper();
		stripper.setSortByPosition(true);
		stripper.setStartPage(index + 1);
		stripper.setEndPage(index + 1);
		return stripper.getText(pdf).strip();
	}

	/**
	 * Scanner software often adds its own OCR text behind the scan, which is unreliable for
	 * handwriting, so a page that is mostly one image is read as an image even if it has text.
	 */
	private static boolean isDigital(PDPage page, String text) throws IOException {
		return text.codePoints().filter(Character::isLetterOrDigit).limit(MIN_TEXT_CHARACTERS).count()
				== MIN_TEXT_CHARACTERS && LargestImage.coverageOf(page) < SCAN_COVERAGE;
	}

	private BufferedImage render(PDFRenderer renderer, PDPage page, int index) throws IOException {
		PDRectangle size = page.getCropBox();
		float scale = properties.maxImageEdge() / Math.max(size.getWidth(), size.getHeight());
		return renderer.renderImage(index, scale, ImageType.RGB);
	}

}
