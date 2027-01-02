package com.invoicescanner.tally;

import java.util.Collection;
import java.util.List;
import java.util.Locale;

import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;

/** The kinds of files that TallyPrime imports. */
public enum TallyFormat {

	/** Every release. */
	XML(new TallyXml(), MediaType.APPLICATION_XML),
	/** Releases after 3.0.1. Can be corrected in Excel before the import. */
	XLSX(new TallyExcel(), MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet")),
	/** From release 7.0. */
	JSON(new TallyJson(), MediaType.APPLICATION_JSON);

	interface Writer {

		byte[] ledgers(Collection<TallyLedger> ledgers);

		byte[] vouchers(List<TallyVoucher> vouchers);

	}

	private final Writer writer;

	private final MediaType mediaType;

	TallyFormat(Writer writer, MediaType mediaType) {
		this.writer = writer;
		this.mediaType = mediaType;
	}

	public byte[] ledgers(Collection<TallyLedger> ledgers) {
		return writer.ledgers(ledgers);
	}

	public byte[] vouchers(List<TallyVoucher> vouchers) {
		return writer.vouchers(vouchers);
	}

	/** @param name without the extension */
	public ResponseEntity<byte[]> download(String name, byte[] content) {
		return ResponseEntity.ok()
			.contentType(mediaType)
			.header(HttpHeaders.CONTENT_DISPOSITION,
					ContentDisposition.attachment()
						.filename(name + "." + name().toLowerCase(Locale.ROOT))
						.build()
						.toString())
			.body(content);
	}

}
