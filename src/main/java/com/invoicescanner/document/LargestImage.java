package com.invoicescanner.document;

import java.io.IOException;
import java.util.List;

import org.apache.pdfbox.contentstream.PDFStreamEngine;
import org.apache.pdfbox.contentstream.operator.Operator;
import org.apache.pdfbox.contentstream.operator.OperatorName;
import org.apache.pdfbox.contentstream.operator.state.Concatenate;
import org.apache.pdfbox.contentstream.operator.state.Restore;
import org.apache.pdfbox.contentstream.operator.state.Save;
import org.apache.pdfbox.cos.COSBase;
import org.apache.pdfbox.cos.COSName;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.graphics.PDXObject;
import org.apache.pdfbox.pdmodel.graphics.form.PDFormXObject;
import org.apache.pdfbox.pdmodel.graphics.image.PDImageXObject;
import org.apache.pdfbox.util.Matrix;

/** Measures how much of a page its largest image covers. */
final class LargestImage extends PDFStreamEngine {

	private double largestArea;

	private LargestImage() {
		addOperator(new Concatenate(this));
		addOperator(new Save(this));
		addOperator(new Restore(this));
	}

	/** Returns 0 for no image and about 1 for an image that fills the page. */
	static double coverageOf(PDPage page) throws IOException {
		LargestImage engine = new LargestImage();
		engine.processPage(page);
		return engine.largestArea / (page.getCropBox().getWidth() * page.getCropBox().getHeight());
	}

	@Override
	protected void processOperator(Operator operator, List<COSBase> operands) throws IOException {
		if (!OperatorName.DRAW_OBJECT.equals(operator.getName()) || operands.isEmpty()
				|| !(operands.getFirst() instanceof COSName name)) {
			super.processOperator(operator, operands);
			return;
		}
		PDXObject object = getResources().getXObject(name);
		if (object instanceof PDImageXObject) {
			Matrix matrix = getGraphicsState().getCurrentTransformationMatrix();
			largestArea = Math.max(largestArea, (double) matrix.getScalingFactorX() * matrix.getScalingFactorY());
		}
		else if (object instanceof PDFormXObject form) {
			showForm(form);
		}
	}

}
