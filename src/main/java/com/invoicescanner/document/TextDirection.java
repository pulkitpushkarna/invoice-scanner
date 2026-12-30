package com.invoicescanner.document;

import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.awt.image.Raster;

/**
 * Tells whether text runs across an image or up and down it. Lines of text make brightness change
 * sharply from row to row but little from column to column, so upright pages score well above 1
 * and sideways ones well below.
 */
final class TextDirection {

	private static final int EDGE = 1000;

	private static final int SEGMENT = 40;

	/** Upright test photos scored 2.2 or more, and sideways ones 0.31 or less. */
	private static final double SIDEWAYS = 0.6;

	private TextDirection() {
	}

	static boolean isSideways(BufferedImage image) {
		double scale = Math.min(1, (double) EDGE / Math.max(image.getWidth(), image.getHeight()));
		BufferedImage grey = new BufferedImage(Math.max(1, (int) (image.getWidth() * scale)),
				Math.max(1, (int) (image.getHeight() * scale)), BufferedImage.TYPE_BYTE_GRAY);
		Graphics2D graphics = grey.createGraphics();
		graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
		graphics.drawImage(image, 0, 0, grey.getWidth(), grey.getHeight(), null);
		graphics.dispose();
		double acrossRows = change(grey.getRaster(), grey.getWidth(), grey.getHeight(), false);
		double acrossColumns = change(grey.getRaster(), grey.getHeight(), grey.getWidth(), true);
		return acrossRows < SIDEWAYS * acrossColumns;
	}

	/** Mean squared change between neighbouring rows, in short segments so a slight tilt does no harm. */
	private static double change(Raster raster, int width, int height, boolean transposed) {
		double sum = 0;
		long count = 0;
		// The outer fifth is often the table the paper lies on.
		for (int x = width / 5; x + SEGMENT <= width * 4 / 5; x += SEGMENT) {
			double previous = Double.NaN;
			for (int y = height / 5; y < height * 4 / 5; y++) {
				double mean = 0;
				for (int i = x; i < x + SEGMENT; i++) {
					mean += transposed ? raster.getSample(y, i, 0) : raster.getSample(i, y, 0);
				}
				mean /= SEGMENT;
				if (!Double.isNaN(previous)) {
					sum += (mean - previous) * (mean - previous);
					count++;
				}
				previous = mean;
			}
		}
		return count == 0 ? 0 : sum / count;
	}

}
