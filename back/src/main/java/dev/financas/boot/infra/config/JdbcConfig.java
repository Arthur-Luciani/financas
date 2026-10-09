package dev.financas.boot.infra.config;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeFormatterBuilder;
import java.util.List;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.convert.converter.Converter;
import org.springframework.data.convert.ReadingConverter;
import org.springframework.data.convert.WritingConverter;
import org.springframework.data.jdbc.core.convert.JdbcCustomConversions;
import org.springframework.data.jdbc.core.dialect.JdbcDialect;

/**
 * Conversões explícitas entre o Spring Data JDBC e o SQLite, que não tem tipo de data, decimal
 * nem boolean: tudo é gravado num formato previsível, nunca pela conversão automática do driver.
 *
 * Dinheiro ({@link BigDecimal}) vira texto decimal ({@code "28477.60"}) para não passar por
 * {@code REAL} (ponto flutuante) e perder centavos. Enums já vão pelo nome, sem conversor.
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
				BooleanToIntegerConverter.INSTANCE, IntegerToBooleanConverter.INSTANCE));
	}

	/**
	 * O SQLite não tem BOOLEAN: colunas {@code INTEGER} 0/1. O driver devolve {@code Integer}, e o
	 * Spring Data JDBC não converte {@code Integer -> boolean} sem um conversor explícito.
	 */
	@WritingConverter
	enum BooleanToIntegerConverter implements Converter<Boolean, Integer> {

		INSTANCE;

		@Override
		public Integer convert(Boolean source) {
			return source ? 1 : 0;
		}
	}

	@ReadingConverter
	enum IntegerToBooleanConverter implements Converter<Integer, Boolean> {

		INSTANCE;

		@Override
		public Boolean convert(Integer source) {
			return source != 0;
		}
	}

	/**
	 * Sempre com 9 casas na fração ({@code 2026-10-09T17:30:00.000000000Z}): com largura fixa, a
	 * ordem do texto é a ordem do tempo, e o SQL pode ordenar e comparar instantes. O
	 * {@code ISO_INSTANT} omite a fração quando é zero, e {@code "…00Z"} ficaria depois de
	 * {@code "…00.500Z"}.
	 */
	@WritingConverter
	enum InstantToTextConverter implements Converter<Instant, String> {

		INSTANCE;

		private static final DateTimeFormatter FIXED_WIDTH = new DateTimeFormatterBuilder().appendInstant(9)
			.toFormatter();

		@Override
		public String convert(Instant source) {
			return FIXED_WIDTH.format(source);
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
}
