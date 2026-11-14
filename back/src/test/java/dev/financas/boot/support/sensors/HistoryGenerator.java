package dev.financas.boot.support.sensors;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.List;

import tools.jackson.databind.node.ObjectNode;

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
			tx.put("id", String.format("7e%04d%02d", month.getYear(), month.getMonthValue())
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

	/** As transações efetivadas do mês modelo, nas fixtures. */
	static List<ObjectNode> model() {
		return PluggyFixtures.transactions()
			.stream()
			.filter(tx -> tx.path("status").asString().equals("POSTED"))
			.filter(tx -> YearMonth.from(LocalDate.ofInstant(Instant.parse(tx.path("date").asString()), ZoneOffset.UTC))
				.equals(MODEL))
			.toList();
	}

}
