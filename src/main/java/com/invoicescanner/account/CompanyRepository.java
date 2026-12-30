package com.invoicescanner.account;

import org.springframework.data.mongodb.repository.MongoRepository;

interface CompanyRepository extends MongoRepository<Company, String> {
}
