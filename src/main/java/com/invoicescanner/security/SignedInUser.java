package com.invoicescanner.security;

import java.util.List;

import com.invoicescanner.account.User;

/** Carries the user's id from sign-in to the token. Emails are not used for that, as they can be reused. */
class SignedInUser extends org.springframework.security.core.userdetails.User {

	private final String id;

	SignedInUser(User user) {
		super(user.email(), user.passwordHash(), List.of());
		this.id = user.id();
	}

	String id() {
		return id;
	}

}
