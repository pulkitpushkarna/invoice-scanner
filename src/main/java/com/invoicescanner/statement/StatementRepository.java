package com.invoicescanner.statement;

import java.util.Optional;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.mongodb.repository.MongoRepository;

interface StatementRepository extends MongoRepository<BankStatement, String> {

	Optional<BankStatement> findByIdAndCompanyId(String id, String companyId);

	Page<BankStatement> findByCompanyId(String companyId, Pageable pageable);

	/** Returns how many were deleted. */
	long deleteByIdAndCompanyId(String id, String companyId);

}
