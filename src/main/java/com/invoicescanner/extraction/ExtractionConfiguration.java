package com.invoicescanner.extraction;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import tools.jackson.databind.json.JsonMapper;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
class ExtractionConfiguration {

	private static final Logger log = LoggerFactory.getLogger(ExtractionConfiguration.class);

	@Bean
	InvoiceExtractor invoiceExtractor(ExtractionProperties extraction, OllamaProperties ollama,
			BedrockProperties bedrock, ModelAnswerParser parser, JsonMapper mapper) {
		return switch (extraction.provider()) {
			case OLLAMA -> {
				log.info("Invoices are read by {} in Ollama at {}", ollama.model(), ollama.baseUrl());
				yield new OllamaInvoiceExtractor(ollama, parser, mapper);
			}
			case BEDROCK -> {
				log.info("Invoices are read by {} in Amazon Bedrock, region {}", bedrock.model(), bedrock.region());
				yield new BedrockInvoiceExtractor(bedrock, BedrockInvoiceExtractor.client(bedrock).build(), parser);
			}
		};
	}

}
