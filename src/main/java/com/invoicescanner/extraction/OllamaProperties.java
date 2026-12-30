package com.invoicescanner.extraction;

import java.net.URI;
import java.time.Duration;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

@Validated
@ConfigurationProperties("ollama")
public record OllamaProperties(@NotNull URI baseUrl, @NotBlank String model, @NotNull Duration timeout,
		@Min(4096) int contextLength, @Min(256) int maxOutputTokens) {
}
