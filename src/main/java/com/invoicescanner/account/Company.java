package com.invoicescanner.account;

import java.time.Instant;

import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;

@Document("companies")
record Company(@Id String id, String name, Instant createdAt) {
}
