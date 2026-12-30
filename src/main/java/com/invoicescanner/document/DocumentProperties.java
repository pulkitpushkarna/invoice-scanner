package com.invoicescanner.document;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

@Validated
@ConfigurationProperties("documents")
public record DocumentProperties(@Min(1) int maxPages, @Min(500) @Max(4000) int maxImageEdge) {
}
