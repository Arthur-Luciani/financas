package dev.financas.domain.recurring;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Function;

import dev.financas.domain.transaction.Transaction;

/**
 * Detecta o que se repete todo mes (mensalidade, assinatura, aluguel) a partir das saidas
 * do dia a dia. Regra de dominio pura; quem chama escolhe as transacoes candidatas (ver
 * {@code application.recurring}).
 *
 * <p>Um favorecido e recorrente quando, dentro dos meses importados considerados:
 * <ul>
 * <li>aparece em pelo menos {@value #MIN_MONTHS} meses, e em pelo menos
 * {@value #MIN_PRESENCE_PERCENT}% dos meses desde a primeira vez que apareceu;</li>
 * <li>tem no maximo {@value #MAX_PER_MONTH} lancamentos por mes (mercado e restaurante
 * frequentes nao sao "contas fixas");</li>
 * <li>tem valor estavel: o total de cada mes fica dentro de +-{@value #TOLERANCE_PERCENT}%
 * do valor tipico (a mediana dos meses);</li>
 * <li>cai perto do mesmo dia do mes: a primeira ocorrencia de cada mes fica a no maximo
 * {@value #MAX_DAY_DISTANCE} dias do dia tipico (conta fixa vence perto do mesmo dia;
 * restaurante e posto nao).</li>
 * </ul>
 *
 * Com so {@value #MIN_MONTHS} meses de historico o resultado e "provavel"
 * ({@link RecurringPayment#confident()} falso): a certeza vem a partir de
 * {@value #CONFIDENT_MONTHS} meses.
 */
public final class RecurringDetector {

	static final int MIN_MONTHS = 2;
	static final int MIN_PRESENCE_PERCENT = 60;
	static final int MAX_PER_MONTH = 2;
	static final int TOLERANCE_PERCENT = 20;
	static final int MAX_DAY_DISTANCE = 7;
	static final int CONFIDENT_MONTHS = 3;

	private RecurringDetector() {
	}

	/**
	 * @param candidates saidas candidatas (ja filtradas), de qualquer mes
	 * @param months     meses importados considerados, em ordem (a janela)
	 * @return recorrentes, do maior valor tipico para o menor
	 */
	public static List<RecurringPayment> detect(List<Transaction> candidates, List<YearMonth> months) {
		return detect(candidates, months, Transaction::counterpartyKey);
	}

	/**
	 * @param groupKey o que agrupa as ocorrencias (nulo = fica de fora): a chave do extrato,
	 *                 ou a identidade de classificacao (regra que da nome, favorecido)
	 */
	public static List<RecurringPayment> detect(List<Transaction> candidates, List<YearMonth> months,
			Function<Transaction, String> groupKey) {
		if (months.size() < MIN_MONTHS) {
			return List.of();
		}
		Map<String, List<Transaction>> byPayee = new LinkedHashMap<>();
		for (Transaction t : candidates) {
			String key = groupKey.apply(t);
			if (key != null && months.contains(YearMonth.from(t.date()))) {
				byPayee.computeIfAbsent(key, k -> new ArrayList<>()).add(t);
			}
		}

		List<RecurringPayment> result = new ArrayList<>();
		byPayee.forEach((key, txs) -> {
			Map<YearMonth, List<Transaction>> perMonth = new TreeMap<>();
			txs.forEach(t -> perMonth.computeIfAbsent(YearMonth.from(t.date()), m -> new ArrayList<>()).add(t));

			if (perMonth.size() < MIN_MONTHS || perMonth.values().stream().anyMatch(l -> l.size() > MAX_PER_MONTH)) {
				return;
			}
			YearMonth first = perMonth.keySet().iterator().next();
			long monthsSinceFirst = months.stream().filter(m -> !m.isBefore(first)).count();
			if (perMonth.size() * 100 < MIN_PRESENCE_PERCENT * monthsSinceFirst) {
				return;
			}

			List<BigDecimal> monthly = perMonth.values()
				.stream()
				.map(l -> l.stream().map(t -> t.amount().negate()).reduce(BigDecimal.ZERO, BigDecimal::add))
				.toList();
			BigDecimal typical = median(monthly);
			BigDecimal tolerance = typical.multiply(BigDecimal.valueOf(TOLERANCE_PERCENT))
				.divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP);
			boolean stable = monthly.stream().allMatch(v -> v.subtract(typical).abs().compareTo(tolerance) <= 0);
			if (!stable || !sameDayOfMonth(perMonth.values())) {
				return;
			}
			List<Transaction> ordered = txs.stream().sorted(Comparator.comparing(Transaction::date)).toList();
			result.add(new RecurringPayment(key, ordered.getLast(), typical, List.copyOf(perMonth.keySet()), ordered,
					perMonth.size() >= CONFIDENT_MONTHS));
		});
		result.sort(Comparator.comparing(RecurringPayment::typicalAmount).reversed());
		return result;
	}

	/** Dia da compra (ou do lancamento) da primeira ocorrencia de cada mes, perto do dia tipico. */
	private static boolean sameDayOfMonth(Collection<List<Transaction>> months) {
		List<Integer> days = months.stream()
			.map(l -> l.stream().min(Comparator.comparing(Transaction::date)).orElseThrow())
			.map(t -> (t.purchaseDate() != null ? t.purchaseDate() : t.date()).getDayOfMonth())
			.sorted()
			.toList();
		int typical = days.get(days.size() / 2);
		return days.stream().allMatch(d -> Math.abs(d - typical) <= MAX_DAY_DISTANCE);
	}

	private static BigDecimal median(List<BigDecimal> values) {
		List<BigDecimal> sorted = values.stream().sorted().toList();
		int n = sorted.size();
		if (n % 2 == 1) {
			return sorted.get(n / 2);
		}
		return sorted.get(n / 2 - 1).add(sorted.get(n / 2)).divide(BigDecimal.valueOf(2), 2, RoundingMode.HALF_UP);
	}
}
