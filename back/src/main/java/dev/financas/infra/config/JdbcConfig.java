package dev.financas.infra.config;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.util.List;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.convert.converter.Converter;
import org.springframework.data.convert.ReadingConverter;
import org.springframework.data.convert.WritingConverter;
import org.springframework.data.jdbc.core.convert.JdbcCustomConversions;
import org.springframework.data.jdbc.core.dialect.JdbcDialect;

import dev.financas.domain.transaction.TransactionKind;

/**
 * Conversoes explicitas Spring Data JDBC <-> SQLite, como no drum-coach: SQLite nao tem
 * tipo nativo de data/decimal/enum, entao tudo e gravado como {@code TEXT} com formato
 * previsivel, nunca por conversao automatica do driver.
 *
 * Dinheiro ({@link BigDecimal}) vira texto decimal ({@code "14250.50"}) para nao passar
 * por {@code REAL} (ponto flutuante) e perder centavos.
 */
@Configuration
public class JdbcConfig {

	@Bean
	public JdbcDialect jdbcDialect() {
		return SqliteJdbcDialect.INSTANCE;
	}

	@Bean
	public JdbcCustomConversions jdbcCustomConversions() {
		return new JdbcCustomConversions(List.of(InstantToTextConverter.INSTANCE, TextToInstantConverter.INSTANCE,
				LocalDateToTextConverter.INSTANCE, TextToLocalDateConverter.INSTANCE,
				YearMonthToTextConverter.INSTANCE, TextToYearMonthConverter.INSTANCE,
				BigDecimalToTextConverter.INSTANCE, TextToBigDecimalConverter.INSTANCE,
				TransactionKindToTextConverter.INSTANCE, TextToTransactionKindConverter.INSTANCE));
	}

	@WritingConverter
	enum InstantToTextConverter implements Converter<Instant, String> {

		INSTANCE;

		@Override
		public String convert(Instant source) {
			return DateTimeFormatter.ISO_INSTANT.format(source);
		}
	}

	@ReadingConverter
	enum TextToInstantConverter implements Converter<String, Instant> {

		INSTANCE;

		@Override
		public Instant convert(String source) {
			return Instant.parse(source);
		}
	}

	@WritingConverter
	enum LocalDateToTextConverter implements Converter<LocalDate, String> {

		INSTANCE;

		@Override
		public String convert(LocalDate source) {
			return source.toString();
		}
	}

	@ReadingConverter
	enum TextToLocalDateConverter implements Converter<String, LocalDate> {

		INSTANCE;

		@Override
		public LocalDate convert(String source) {
			return LocalDate.parse(source);
		}
	}

	@WritingConverter
	enum YearMonthToTextConverter implements Converter<YearMonth, String> {

		INSTANCE;

		@Override
		public String convert(YearMonth source) {
			return source.toString();
		}
	}

	@ReadingConverter
	enum TextToYearMonthConverter implements Converter<String, YearMonth> {

		INSTANCE;

		@Override
		public YearMonth convert(String source) {
			return YearMonth.parse(source);
		}
	}

	@WritingConverter
	enum BigDecimalToTextConverter implements Converter<BigDecimal, String> {

		INSTANCE;

		@Override
		public String convert(BigDecimal source) {
			return source.toPlainString();
		}
	}

	@ReadingConverter
	enum TextToBigDecimalConverter implements Converter<String, BigDecimal> {

		INSTANCE;

		@Override
		public BigDecimal convert(String source) {
			return new BigDecimal(source);
		}
	}

	@WritingConverter
	enum TransactionKindToTextConverter implements Converter<TransactionKind, String> {

		INSTANCE;

		@Override
		public String convert(TransactionKind source) {
			return source.name();
		}
	}

	@ReadingConverter
	enum TextToTransactionKindConverter implements Converter<String, TransactionKind> {

		INSTANCE;

		@Override
		public TransactionKind convert(String source) {
			return TransactionKind.valueOf(source);
		}
	}
}
