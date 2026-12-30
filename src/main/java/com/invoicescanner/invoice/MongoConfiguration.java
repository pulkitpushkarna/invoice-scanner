package com.invoicescanner.invoice;

import java.time.LocalDate;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.convert.converter.Converter;
import org.springframework.data.convert.ReadingConverter;
import org.springframework.data.convert.WritingConverter;
import org.springframework.data.mongodb.core.convert.MongoCustomConversions;
import org.springframework.data.mongodb.core.convert.MongoCustomConversions.BigDecimalRepresentation;

/**
 * Stores money as Decimal128, and dates as ISO strings. By default a LocalDate becomes a timestamp
 * at local midnight, which can read back as another day in another time zone.
 */
@Configuration(proxyBeanMethods = false)
class MongoConfiguration {

	@Bean
	MongoCustomConversions mongoCustomConversions() {
		return MongoCustomConversions.create(adapter -> adapter.bigDecimal(BigDecimalRepresentation.DECIMAL128)
			.registerConverter(new LocalDateToString())
			.registerConverter(new StringToLocalDate()));
	}

	@WritingConverter
	static class LocalDateToString implements Converter<LocalDate, String> {

		@Override
		public String convert(LocalDate source) {
			return source.toString();
		}

	}

	@ReadingConverter
	static class StringToLocalDate implements Converter<String, LocalDate> {

		@Override
		public LocalDate convert(String source) {
			return LocalDate.parse(source);
		}

	}

}
