package com.invoicescanner.account;

public enum Role {
	/** Registered the company. Manages its users, deletes invoices, and can do everything an uploader can. */
	ADMIN,
	/** Uploads invoices and sees those of the company. */
	UPLOADER
}
