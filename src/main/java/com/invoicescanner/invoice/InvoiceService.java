package com.invoicescanner.invoice;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;
import java.util.function.Supplier;

import com.invoicescanner.document.DocumentReader;
import com.invoicescanner.document.InvoiceDocument;
import com.invoicescanner.extraction.Extraction;
import com.invoicescanner.extraction.ExtractionException;
import com.invoicescanner.extraction.InvoiceExtractor;
import com.invoicescanner.security.Caller;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;

@Service
class InvoiceService {

	private static final Logger log = LoggerFactory.getLogger(InvoiceService.class);

	private final DocumentReader reader;

	private final InvoiceExtractor extractor;

	private final InvoiceReviewer reviewer;

	private final DuplicateFinder duplicates;

	private final InvoiceRepository repository;

	InvoiceService(DocumentReader reader, InvoiceExtractor extractor, InvoiceReviewer reviewer,
			DuplicateFinder duplicates, InvoiceRepository repository) {
		this.reader = reader;
		this.extractor = extractor;
		this.reviewer = reviewer;
		this.duplicates = duplicates;
		this.repository = repository;
	}

	/**
	 * Reads and stores an invoice. A failed extraction is stored too, then reported to the caller.
	 * @param progress is told about each stage as it starts
	 */
	Invoice scan(Caller caller, String fileName, byte[] content, Consumer<ScanStage> progress) {
		String companyId = caller.isMachine() ? null : caller.user().companyId();
		String uploadedBy = caller.isMachine() ? null : caller.user().name();
		progress.accept(ScanStage.PREPARING);
		InvoiceDocument document = reader.read(content);
		Reading reading;
		try {
			reading = read(document, progress);
		}
		catch (ExtractionException ex) {
			Invoice failed = repository.save(new Invoice(null, fileName, document.pageCount(), null,
					InvoiceStatus.FAILED, List.of(), ex.getMessage(), extractor.model(), null, Instant.now(), companyId,
					uploadedBy));
			log.warn("Extraction failed for invoice {}: {}", failed.id(), ex.getMessage(), ex.getCause());
			throw new ScanFailedException(failed.id(), ex);
		}
		Extraction extraction = reading.extraction();
		List<String> reasons = new ArrayList<>(reading.reviewReasons());
		// Not part of the review above, as reading a photo again would not help. The machine client has no
		// company, and may upload the same samples many times.
		if (companyId != null) {
			duplicates.find(companyId, extraction.data())
				.ifPresent(earlier -> reasons.add("possible duplicate: this invoice was already uploaded as \""
						+ earlier.fileName() + "\""));
		}
		return repository.save(new Invoice(null, fileName, document.pageCount(), sourceType(document, extraction),
				reasons.isEmpty() ? InvoiceStatus.COMPLETED : InvoiceStatus.NEEDS_REVIEW, reasons, null,
				extractor.model(), extraction.data(), Instant.now(), companyId, uploadedBy));
	}

	private record Reading(Extraction extraction, List<String> reviewReasons) {
	}

	/** Keeps the reading with the fewest problems, and stops at the first one without any. */
	private Reading read(InvoiceDocument document, Consumer<ScanStage> progress) {
		progress.accept(ScanStage.READING);
		Reading best = readOnce(document);
		progress.accept(ScanStage.CHECKING);
		for (Supplier<InvoiceDocument> retry : document.retries()) {
			if (best.reviewReasons().isEmpty()) {
				break;
			}
			Reading next = readOnce(retry.get());
			if (next.reviewReasons().size() < best.reviewReasons().size() && !fillsInAmounts(best, next)) {
				best = next;
			}
		}
		return best;
	}

	/**
	 * An amount that was unreadable at first may be worked out by the model on the next try, and it
	 * would then add up perfectly. Better to leave it for a person.
	 */
	private static boolean fillsInAmounts(Reading before, Reading after) {
		InvoiceData first = before.extraction().data();
		InvoiceData second = after.extraction().data();
		return (first.subtotal() == null && second.subtotal() != null) || (first.tax() == null && second.tax() != null)
				|| (first.total() == null && second.total() != null);
	}

	private Reading readOnce(InvoiceDocument document) {
		Extraction extraction = extractor.extract(document);
		List<String> reasons = new ArrayList<>(reviewer.review(extraction.data()));
		if (extraction.customerUncertain()) {
			reasons.add("customerName differs between \"Billed to\" and \"Shipped to\"");
		}
		if (extraction.vendorGstinUncertain()) {
			reasons.add("vendorGstin could not be told apart from customerGstin");
		}
		return new Reading(extraction, List.copyOf(reasons));
	}

	/** Users only find the invoices of their own company. The machine client finds all of them. */
	Optional<Invoice> find(Caller caller, String id) {
		return caller.isMachine() ? repository.findById(id)
				: repository.findByIdAndCompanyId(id, caller.user().companyId());
	}

	/** Returns false when the company has no such invoice. */
	boolean delete(String companyId, String id) {
		return repository.deleteByIdAndCompanyId(id, companyId) > 0;
	}

	Page<Invoice> list(Caller caller, InvoiceStatus status, Pageable pageable) {
		if (!caller.isMachine()) {
			String companyId = caller.user().companyId();
			return status == null ? repository.findByCompanyId(companyId, pageable)
					: repository.findByCompanyIdAndStatus(companyId, status, pageable);
		}
		return status == null ? repository.findAll(pageable) : repository.findByStatus(status, pageable);
	}

	private static SourceType sourceType(InvoiceDocument document, Extraction extraction) {
		if (document.isDigital()) {
			return SourceType.DIGITAL;
		}
		return extraction.handwritten() ? SourceType.HANDWRITTEN : SourceType.SCANNED;
	}

}
