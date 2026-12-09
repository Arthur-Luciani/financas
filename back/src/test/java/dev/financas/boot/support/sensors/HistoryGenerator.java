package dev.financas.boot.support.sensors;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import tools.jackson.databind.node.ObjectNode;

import dev.financas.sources.infra.pluggy.PluggyTranslator;

import dev.financas.sources.infra.pluggy.PluggyFixtures;

/**
 * O histórico do fluxo de escala (ADR-0052): meses de extrato no formato do Pluggy, como a demonstração os entrega
 * ({@code DemoGateway}), para o {@code FakePluggy} servir à sincronização de verdade. O mês modelo são as transações
 * efetivadas de setembro das fixtures ({@link PluggyFixtures#transactions()}): cada mês as repete, no mesmo dia e na
 * mesma hora, com os mesmos favorecidos, descrições e valores e outro id. Assim mais meses fazem crescer só o
 * histórico, não o cadastro.
 */
public final class HistoryGenerator {

	/** O mês das fixtures que serve de modelo. */
	public static final YearMonth MODEL = YearMonth.of(2026, 9);

	private HistoryGenerator() {
	}

	/** Os meses de {@code first} a {@code last}, em ordem, cada um com o mês modelo. */
	public static List<ObjectNode> months(YearMonth first, YearMonth last) {
		List<ObjectNode> transactions = new ArrayList<>();
		for (YearMonth month = first; !month.isAfter(last); month = month.plusMonths(1)) {
			transactions.addAll(month(month));
		}
		return transactions;
	}

	/** O mês modelo deslocado para {@code month}. */
	public static List<ObjectNode> month(YearMonth month) {
		List<ObjectNode> transactions = new ArrayList<>();
		for (ObjectNode model : model()) {
			ObjectNode tx = model.deepCopy();
			ZonedDateTime date = Instant.parse(model.path("date").asString()).atZone(ZoneOffset.UTC);
			tx.put("date", date.withYear(month.getYear()).withMonth(month.getMonthValue()).toInstant().toString());
			// o id do Pluggy é um UUID: o mês entra no primeiro bloco, no lugar do "7e000000" das fixtures
			tx.put("id", String.format(Locale.ROOT, "7e%04d%02d", month.getYear(), month.getMonthValue())
					+ model.path("id").asString().substring(8));
			transactions.add(tx);
		}
		return transactions;
	}

	/**
	 * O saldo que o banco informa para estas transações: a soma delas. Assim a âncora bate com os lançamentos e o
	 * Cofre não cria a abertura de saldo, que cairia no primeiro dia do histórico (dentro do mês pedido, se for o
	 * único).
	 */
	public static String balance(List<ObjectNode> transactions) {
		return transactions.stream()
			.map(tx -> tx.path("amount").decimalValue())
			.reduce(BigDecimal.ZERO, BigDecimal::add)
			.toPlainString();
	}

	/**
	 * As transações efetivadas do mês modelo, nas fixtures. A cópia troca o ano e o mês do instante em UTC; por isso o
	 * modelo só aceita o dia que existe em todo mês e que é o mesmo em UTC e no fuso do Cofre (senão a cópia cairia em
	 * outro dia ou em outro mês do que as rotas pedem).
	 */
	static List<ObjectNode> model() {
		List<ObjectNode> model = PluggyFixtures.transactions()
			.stream()
			.filter(tx -> tx.path("status").asString().equals("POSTED"))
			.filter(tx -> YearMonth.from(utcDay(tx)).equals(MODEL))
			.toList();
		for (ObjectNode tx : model) {
			LocalDate day = utcDay(tx);
			LocalDate local = LocalDate.ofInstant(Instant.parse(tx.path("date").asString()), PluggyTranslator.ZONE);
			if (day.getDayOfMonth() > 28 || !day.equals(local)) {
				throw new IllegalStateException("a transação modelo " + tx.path("id").asString()
						+ " não pode ser copiada para todo mês: " + tx.path("date").asString());
			}
		}
		return model;
	}

	private static LocalDate utcDay(ObjectNode tx) {
		return LocalDate.ofInstant(Instant.parse(tx.path("date").asString()), ZoneOffset.UTC);
	}

}
