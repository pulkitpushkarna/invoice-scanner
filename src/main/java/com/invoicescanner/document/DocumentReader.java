package com.invoicescanner.document;

import java.util.Arrays;
import java.util.List;

import com.invoicescanner.document.InvalidDocumentException.Reason;

import org.springframework.stereotype.Component;

/** Recognises the file by its first bytes; the file name and declared type are not trusted. */
@Component
public class DocumentReader {

	private static final byte[] PDF = { '%', 'P', 'D', 'F', '-' };

	private static final byte[] PNG = { (byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1a, '\n' };

	private static final byte[] JPEG = { (byte) 0xff, (byte) 0xd8, (byte) 0xff };

	private final PdfReader pdfReader;

	private final PageImages images;

	DocumentReader(PdfReader pdfReader, PageImages images) {
		this.pdfReader = pdfReader;
		this.images = images;
	}

	public InvoiceDocument read(byte[] content) {
		if (content.length == 0) {
			throw new InvalidDocumentException(Reason.EMPTY, "The uploaded file is empty");
		}
		if (startsWith(content, PDF)) {
			return pdfReader.read(content);
		}
		if (startsWith(content, PNG) || startsWith(content, JPEG)) {
			return images.read(content);
		}
		throw new InvalidDocumentException(Reason.UNSUPPORTED_TYPE, "Only PDF, PNG and JPEG files are supported");
	}

	private static boolean startsWith(byte[] content, byte[] signature) {
		return content.length >= signature.length
				&& Arrays.equals(content, 0, signature.length, signature, 0, signature.length);
	}

}
