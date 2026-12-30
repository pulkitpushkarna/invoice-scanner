package com.invoicescanner.security;

import com.invoicescanner.account.User;

/** Who sent a request: a company's user, or the trusted machine client, for which {@code user} is null. */
public record Caller(User user) {

	public boolean isMachine() {
		return user == null;
	}

}
