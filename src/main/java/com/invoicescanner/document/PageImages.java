package com.invoicescanner.document;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.AffineTransform;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.function.Supplier;

import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;

import com.drew.imaging.ImageMetadataReader;
import com.drew.imaging.ImageProcessingException;
import com.drew.metadata.exif.ExifIFD0Directory;
import com.invoicescanner.document.InvalidDocumentException.Reason;

import org.springframework.stereotype.Component;

/** Prepares images for the model: upright, on white, and no larger than the configured edge. */
@Component
class PageImages {

	/** Checked before decoding, so a small file cannot expand to fill the memory. */
	private static final long MAX_PIXELS = 60_000_000;

	/** EXIF orientation values, also used for turning sideways photos. */
	private static final int UPRIGHT = 1;

	private static final int CLOCKWISE = 6;

	private static final int COUNTER_CLOCKWISE = 8;

	private final int maxEdge;

	PageImages(DocumentProperties properties) {
		this.maxEdge = properties.maxImageEdge();
	}

	/**
	 * Reads a photo. If its text runs up or down the image, the photo is turned, clockwise first. A
	 * larger rendering is offered as a retry: it shows small print better but takes the model longer.
	 */
	InvoiceDocument read(byte[] content) {
		BufferedImage image = normalize(content, maxEdge, false);
		int turned = TextDirection.isSideways(image) ? CLOCKWISE : UPRIGHT;
		List<Supplier<InvoiceDocument>> retries = new ArrayList<>();
		retries.add(() -> new InvoiceDocument(page(normalize(content, maxEdge * 4 / 3, true), turned)));
		if (turned == CLOCKWISE) {
			retries.add(() -> new InvoiceDocument(page(image, COUNTER_CLOCKWISE)));
		}
		return new InvoiceDocument(page(image, turned), List.copyOf(retries));
	}

	private List<InvoiceDocument.Page> page(BufferedImage image, int orientation) {
		return List.of(new InvoiceDocument.ImagePage(png(orientation == UPRIGHT ? image : turn(image, orientation))));
	}

	private static BufferedImage turn(BufferedImage image, int orientation) {
		BufferedImage target = new BufferedImage(image.getHeight(), image.getWidth(), BufferedImage.TYPE_INT_RGB);
		Graphics2D graphics = target.createGraphics();
		graphics.drawImage(image, upright(orientation, target.getWidth(), target.getHeight()), null);
		graphics.dispose();
		return target;
	}

	private BufferedImage normalize(byte[] content, int edge, boolean enlarge) {
		BufferedImage source = decode(content);
		int orientation = orientation(content);
		boolean sideways = orientation >= 5;
		int width = sideways ? source.getHeight() : source.getWidth();
		int height = sideways ? source.getWidth() : source.getHeight();
		double scale = (double) edge / Math.max(width, height);
		if (!enlarge) {
			scale = Math.min(1, scale);
		}

		BufferedImage target = new BufferedImage(Math.max(1, (int) Math.round(width * scale)),
				Math.max(1, (int) Math.round(height * scale)), BufferedImage.TYPE_INT_RGB);
		Graphics2D graphics = target.createGraphics();
		graphics.setColor(Color.WHITE);
		graphics.fillRect(0, 0, target.getWidth(), target.getHeight());
		graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
		AffineTransform transform = AffineTransform.getScaleInstance(scale, scale);
		transform.concatenate(upright(orientation, width, height));
		graphics.drawImage(source, transform, null);
		graphics.dispose();
		return target;
	}

	byte[] png(BufferedImage image) {
		try (ByteArrayOutputStream out = new ByteArrayOutputStream()) {
			ImageIO.write(image, "png", out);
			return out.toByteArray();
		}
		catch (IOException ex) {
			throw new UncheckedIOException(ex);
		}
	}

	private static BufferedImage decode(byte[] content) {
		try (ImageInputStream input = ImageIO.createImageInputStream(new ByteArrayInputStream(content))) {
			Iterator<ImageReader> readers = ImageIO.getImageReaders(input);
			if (!readers.hasNext()) {
				throw new InvalidDocumentException(Reason.UNREADABLE, "The image could not be read");
			}
			ImageReader reader = readers.next();
			try {
				reader.setInput(input);
				if ((long) reader.getWidth(0) * reader.getHeight(0) > MAX_PIXELS) {
					throw new InvalidDocumentException(Reason.UNREADABLE,
							"The image is larger than " + MAX_PIXELS / 1_000_000 + " megapixels");
				}
				return reader.read(0);
			}
			finally {
				reader.dispose();
			}
		}
		catch (IOException | IllegalArgumentException ex) {
			throw new InvalidDocumentException(Reason.UNREADABLE, "The image could not be read", ex);
		}
	}

	/** Phones often store photos sideways and record the rotation in EXIF, which ImageIO ignores. */
	private static int orientation(byte[] content) {
		try {
			ExifIFD0Directory exif = ImageMetadataReader.readMetadata(new ByteArrayInputStream(content))
				.getFirstDirectoryOfType(ExifIFD0Directory.class);
			Integer value = exif == null ? null : exif.getInteger(ExifIFD0Directory.TAG_ORIENTATION);
			return value == null || value < 1 || value > 8 ? 1 : value;
		}
		catch (ImageProcessingException | IOException ex) {
			return 1;
		}
	}

	/** Maps stored pixels to an upright image of the given size, for EXIF orientations 1 to 8. */
	private static AffineTransform upright(int orientation, int w, int h) {
		return switch (orientation) {
			case 2 -> new AffineTransform(-1, 0, 0, 1, w, 0);
			case 3 -> new AffineTransform(-1, 0, 0, -1, w, h);
			case 4 -> new AffineTransform(1, 0, 0, -1, 0, h);
			case 5 -> new AffineTransform(0, 1, 1, 0, 0, 0);
			case 6 -> new AffineTransform(0, 1, -1, 0, w, 0);
			case 7 -> new AffineTransform(0, -1, -1, 0, w, h);
			case 8 -> new AffineTransform(0, -1, 1, 0, 0, h);
			default -> new AffineTransform();
		};
	}

}
