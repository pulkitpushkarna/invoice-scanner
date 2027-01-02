package com.invoicescanner.invoice;

import java.util.List;
import java.util.Optional;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.repository.MongoRepository;

interface InvoiceRepository extends MongoRepository<Invoice, String> {

	Optional<Invoice> findByIdAndCompanyId(String id, String companyId);

	List<Invoice> findByCompanyIdOrderByCreatedAt(String companyId);

	/** Returns how many were deleted. */
	long deleteByIdAndCompanyId(String id, String companyId);

	Page<Invoice> findByCompanyId(String companyId, Pageable pageable);

	Page<Invoice> findByCompanyIdAndStatus(String companyId, InvoiceStatus status, Pageable pageable);

	List<Invoice> findByCompanyIdAndDataInvoiceNumberRegex(String companyId, String invoiceNumber, Sort sort);

	Page<Invoice> findByStatus(InvoiceStatus status, Pageable pageable);

}
