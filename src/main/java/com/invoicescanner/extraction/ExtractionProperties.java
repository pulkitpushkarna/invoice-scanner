package com.invoicescanner.extraction;

import jakarta.validation.constraints.NotNull;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/** Where the model runs: in Ollama for development, or in Amazon Bedrock. */
@Validated
@ConfigurationProperties("extraction")
public record ExtractionProperties(@NotNull Provider provider) {

	public enum Provider {

		OLLAMA, BEDROCK

	}

}
