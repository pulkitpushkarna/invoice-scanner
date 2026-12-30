package com.invoicescanner.account;

import java.time.Instant;

import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;

/** A person who can sign in. The email is stored in lower case and is unique across all companies. */
@Document("users")
public record User(@Id String id, String companyId, String name, String email, String passwordHash, Role role,
		Instant createdAt) {

	/** Keeps the password hash out of logs. */
	@Override
	public String toString() {
		return "User[id=" + id + ", companyId=" + companyId + ", role=" + role + "]";
	}

}
