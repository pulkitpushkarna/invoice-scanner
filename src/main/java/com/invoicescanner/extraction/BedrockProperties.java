package com.invoicescanner.extraction;

import java.time.Duration;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/** Credentials are not among these: the AWS SDK finds them itself, for example the role of the server. */
@Validated
@ConfigurationProperties("bedrock")
public record BedrockProperties(@NotBlank String region, @NotBlank String model, @NotNull Duration timeout,
		@Min(256) int maxOutputTokens) {
}
