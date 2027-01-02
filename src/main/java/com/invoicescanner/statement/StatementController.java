package com.invoicescanner.statement;

import java.io.IOException;
import java.time.LocalDate;
import java.util.List;
import java.util.Locale;

import com.invoicescanner.security.Caller;
import com.invoicescanner.tally.TallyFile;
import com.invoicescanner.tally.TallyFormat;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import org.springframework.data.domain.PageRequest;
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

/** Bank statements. Only company admins get here, see the security configuration. */
@RestController
@RequestMapping("/api/statements")
class StatementController {

	record EnteredParty(@Size(max = 200) String name) {
	}

	private final StatementService service;

	StatementController(StatementService service) {
		this.service = service;
	}

	@PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
	ResponseEntity<BankStatement> upload(@AuthenticationPrincipal Caller caller,
			@RequestPart("file") MultipartFile file) throws IOException {
		BankStatement statement = service.add(caller.user(), file.getOriginalFilename(), file.getBytes());
		return ResponseEntity
			.created(ServletUriComponentsBuilder.fromCurrentRequest().path("/{id}").build(statement.id()))
			.body(statement);
	}

	@GetMapping
	PagedModel<BankStatement> list(@AuthenticationPrincipal Caller caller,
			@PageableDefault(size = 20, sort = "createdAt", direction = Direction.DESC) Pageable pageable) {
		return new PagedModel<>(service.list(caller.user().companyId(), pageable));
	}

	@GetMapping("/{id}")
	BankStatement get(@AuthenticationPrincipal Caller caller, @PathVariable String id) {
		return service.find(caller.user().companyId(), id).orElseThrow(() -> notFound(id));
	}

	/** Always in the order of the statement. */
	@GetMapping("/{id}/transactions")
	PagedModel<BankTransaction> transactions(@AuthenticationPrincipal Caller caller, @PathVariable String id,
			@PageableDefault(size = 50) Pageable pageable) {
		String companyId = caller.user().companyId();
		if (service.find(companyId, id).isEmpty()) {
			throw notFound(id);
		}
		return new PagedModel<>(service.transactions(companyId, id,
				PageRequest.of(pageable.getPageNumber(), pageable.getPageSize())));
	}

	/**
	 * A file for TallyPrime. The ledgers have to be imported before the vouchers.
	 * @param byName whether each name gets its own ledger, or everything goes to the suspense ledger
	 * @param from the first day to export, and {@code to} the last; the whole statement without them
	 */
	@GetMapping("/{id}/tally")
	ResponseEntity<byte[]> tally(@AuthenticationPrincipal Caller caller, @PathVariable String id,
			@RequestParam TallyFile file,
			@RequestParam(defaultValue = "XML") TallyFormat format,
			@RequestParam @NotBlank @Size(max = 200) String bankLedger,
			@RequestParam @NotBlank @Size(max = 200) String suspenseLedger, @RequestParam boolean byName,
			@RequestParam(required = false) LocalDate from, @RequestParam(required = false) LocalDate to) {
		String companyId = caller.user().companyId();
		BankStatement statement = service.find(companyId, id).orElseThrow(() -> notFound(id));
		if (bankLedger.strip().equalsIgnoreCase(suspenseLedger.strip())) {
			throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
					"The bank ledger and the ledger for unknown names must be different");
		}
		List<BankTransaction> all = service.allTransactions(companyId, id);
		List<BankTransaction> chosen = all.stream()
			.filter(transaction -> from == null || !transaction.date().isBefore(from))
			.filter(transaction -> to == null || !transaction.date().isAfter(to))
			.toList();
		if (chosen.isEmpty()) {
			throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "There are no transactions between these dates");
		}
		TallyExport export = new TallyExport(bankLedger.strip(), suspenseLedger.strip(), byName, all);
		String name = "tally-" + file.name().toLowerCase(Locale.ROOT) + "-" + statement.accountEnding() + "-"
				+ (from == null ? statement.from() : from) + "-to-" + (to == null ? statement.to() : to);
		return format.download(name,
				file == TallyFile.LEDGERS ? export.ledgers(chosen, format) : export.vouchers(chosen, format));
	}

	/** Only for a transaction without a printed name. An empty name removes the one entered before. */
	@PutMapping("/{id}/transactions/{transactionId}/party")
	BankTransaction enterParty(@AuthenticationPrincipal Caller caller, @PathVariable String id,
			@PathVariable String transactionId, @Valid @RequestBody EnteredParty party) {
		String name = party.name() == null || party.name().isBlank() ? null : party.name().strip();
		BankTransaction transaction = service.enterParty(caller.user().companyId(), id, transactionId, name)
			.orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
					"This statement has no transaction with id " + transactionId));
		if (transaction.party() != null) {
			throw new ResponseStatusException(HttpStatus.CONFLICT,
					"The bank printed a name for this transaction, so it cannot be changed");
		}
		return transaction;
	}

	@DeleteMapping("/{id}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void delete(@AuthenticationPrincipal Caller caller, @PathVariable String id) {
		if (!service.delete(caller.user().companyId(), id)) {
			throw notFound(id);
		}
	}

	private static ResponseStatusException notFound(String id) {
		return new ResponseStatusException(HttpStatus.NOT_FOUND, "No bank statement with id " + id);
	}

}
