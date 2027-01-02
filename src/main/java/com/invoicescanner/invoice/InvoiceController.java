package com.invoicescanner.invoice;

import java.io.IOException;
import java.util.UUID;

import com.invoicescanner.security.Caller;
import jakarta.validation.Valid;

import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort.Direction;
import org.springframework.data.web.PageableDefault;
import org.springframework.data.web.PagedModel;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

@RestController
@RequestMapping("/api/invoices")
class InvoiceController {

	private final InvoiceService service;

	private final ScanProgress progress;

	InvoiceController(InvoiceService service, ScanProgress progress) {
		this.service = service;
		this.progress = progress;
	}

	/** With an {@code uploadId} chosen by the client, the client can follow the upload meanwhile. */
	@PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
	ResponseEntity<Invoice> upload(@AuthenticationPrincipal Caller caller,
			@RequestPart("file") MultipartFile file, @RequestParam(required = false) UUID uploadId) throws IOException {
		Invoice invoice;
		try {
			invoice = service.scan(caller, file.getOriginalFilename(), file.getBytes(), stage -> {
				if (uploadId != null) {
					progress.set(caller, uploadId, stage);
				}
			});
		}
		finally {
			if (uploadId != null) {
				progress.remove(caller, uploadId);
			}
		}
		return ResponseEntity
			.created(ServletUriComponentsBuilder.fromCurrentRequest().path("/{id}").build(invoice.id()))
			.body(invoice);
	}

	record Progress(ScanStage stage) {
	}

	@GetMapping("/progress/{uploadId}")
	Progress progress(@AuthenticationPrincipal Caller caller, @PathVariable UUID uploadId) {
		return new Progress(progress.get(caller, uploadId));
	}

	@GetMapping("/{id}")
	Invoice get(@AuthenticationPrincipal Caller caller, @PathVariable String id) {
		return service.find(caller, id).orElseThrow(() -> notFound(id));
	}

	/** For values that the invoice does not show. Every user of the company may enter them. */
	@PutMapping("/{id}/details")
	Invoice enterDetails(@AuthenticationPrincipal Caller caller, @PathVariable String id,
			@Valid @RequestBody InvoiceDetails details) {
		Invoice invoice = service.find(caller, id).orElseThrow(() -> notFound(id));
		if (invoice.data() == null) {
			throw new ResponseStatusException(HttpStatus.CONFLICT, "This invoice could not be read. Upload it again");
		}
		if (details.hasInvalidGstin()) {
			throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "This is not a valid GSTIN");
		}
		try {
			return service.enter(invoice, details).orElseThrow(() -> notFound(id));
		}
		catch (InvoiceDetails.ReadFromInvoiceException ex) {
			throw new ResponseStatusException(HttpStatus.CONFLICT, ex.getMessage(), ex);
		}
	}

	/** Only company admins get here, see the security configuration. */
	@DeleteMapping("/{id}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void delete(@AuthenticationPrincipal Caller caller, @PathVariable String id) {
		if (!service.delete(caller.user().companyId(), id)) {
			throw notFound(id);
		}
	}

	private static ResponseStatusException notFound(String id) {
		return new ResponseStatusException(HttpStatus.NOT_FOUND, "No invoice with id " + id);
	}

	@GetMapping
	PagedModel<Invoice> list(@AuthenticationPrincipal Caller caller,
			@RequestParam(required = false) InvoiceStatus status,
			@PageableDefault(size = 20, sort = "createdAt", direction = Direction.DESC) Pageable pageable) {
		return new PagedModel<>(service.list(caller, status, pageable));
	}

}
