package com.invoicescanner.account;

import java.util.List;
import java.util.Optional;

import org.springframework.data.mongodb.repository.MongoRepository;

interface UserRepository extends MongoRepository<User, String> {

	Optional<User> findByEmail(String email);

	Optional<User> findByIdAndCompanyId(String id, String companyId);

	List<User> findByCompanyIdOrderByCreatedAt(String companyId);

}
