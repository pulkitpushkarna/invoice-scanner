package com.invoicescanner.security;

import java.time.Duration;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

@Validated
@ConfigurationProperties("security")
record SecurityProperties(@NotBlank String clientId,
		@Size(min = 32, message = "must have at least 32 characters; set INVOICE_CLIENT_SECRET, see .env.example") String clientSecret,
		@NotNull Duration tokenLifetime, @NotBlank String webUrl) {

	/** Keeps the secret out of logs. */
	@Override
	public String toString() {
		return "SecurityProperties[clientId=" + clientId + "]";
	}

}
