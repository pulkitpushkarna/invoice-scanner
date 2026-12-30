package com.invoicescanner.extraction;

import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.ConfigDataApplicationContextInitializer;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;

import static org.assertj.core.api.Assertions.assertThat;

/** Uses the settings in application.yaml. */
class ExtractionConfigurationTests {

	private final ApplicationContextRunner app = new ApplicationContextRunner()
		.withInitializer(new ConfigDataApplicationContextInitializer())
		.withBean(JsonMapper.class, JsonMapper::new)
		.withUserConfiguration(Settings.class);

	@Configuration
	@EnableConfigurationProperties({ ExtractionProperties.class, OllamaProperties.class, BedrockProperties.class })
	@Import({ ExtractionConfiguration.class, ModelAnswerParser.class })
	static class Settings {

	}

	@Test
	void usesOllamaUnlessToldOtherwise() {
		app.withPropertyValues("INVOICE_MODEL_PROVIDER=")
			.run(context -> assertThat(context).hasFailed());
		app.run(context -> assertThat(context).getBean(InvoiceExtractor.class)
			.isInstanceOf(OllamaInvoiceExtractor.class));
	}

	@Test
	void usesBedrockWhenChosen() {
		app.withPropertyValues("INVOICE_MODEL_PROVIDER=bedrock", "BEDROCK_MODEL=some-model")
			.run(context -> assertThat(context.getBean(InvoiceExtractor.class))
				.isInstanceOf(BedrockInvoiceExtractor.class)
				.extracting(InvoiceExtractor::model)
				.isEqualTo("some-model"));
	}

	@Test
	void doesNotStartWithAnUnknownProvider() {
		app.withPropertyValues("INVOICE_MODEL_PROVIDER=other").run(context -> assertThat(context).hasFailed());
	}

}
