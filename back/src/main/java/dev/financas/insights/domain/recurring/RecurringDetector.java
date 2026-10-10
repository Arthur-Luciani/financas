package dev.financas.insights.domain.recurring;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;

import dev.financas.ledger.domain.Money;

/**
 * Detecta o que se repete todo mês (mensalidade, assinatura, aluguel) a partir das saídas do dia a
 * dia (porte do {@code RecurringDetector} do v0, ADR-0007). Quem chama escolhe os candidatos
 * ({@link RecurringCandidate#of}).
 *
 * <p>Um grupo é recorrente quando, dentro dos meses com dado considerados:
 * <ul>
 * <li>aparece em pelo menos {@value #MIN_MONTHS} meses, e em pelo menos
 * {@value #MIN_PRESENCE_PERCENT}% dos meses desde a primeira vez que apareceu;</li>
 * <li>tem no máximo {@value #MAX_PER_MONTH} lançamentos por mês (mercado e restaurante frequentes não
 * são "contas fixas");</li>
 * <li>tem valor estável: o total de cada mês fica dentro de ±{@value #TOLERANCE_PERCENT}% do valor
 * típico (a mediana dos meses);</li>
 * <li>cai perto do mesmo dia do mês: a primeira ocorrência de cada mês fica a no máximo
 * {@value #MAX_DAY_DISTANCE} dias do dia típico, pela data da operação.</li>
 * </ul>
 * Com só {@value #MIN_MONTHS} meses o resultado é "provável": a certeza vem a partir de
 * {@value #CONFIDENT_MONTHS}.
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
	 * @param candidates as saídas candidatas, de qualquer mês
	 * @param months     os meses com dado considerados, em ordem (a janela)
	 * @return os recorrentes, do maior valor típico para o menor
	 */
	public static List<RecurringPayment> detect(Collection<RecurringCandidate> candidates, List<YearMonth> months) {
		if (months.size() < MIN_MONTHS) {
			return List.of();
		}
		Map<String, List<RecurringCandidate>> byGroup = new LinkedHashMap<>();
		for (RecurringCandidate candidate : candidates) {
			if (months.contains(YearMonth.from(candidate.date()))) {
				byGroup.computeIfAbsent(candidate.groupKey(), key -> new ArrayList<>()).add(candidate);
			}
		}
		List<RecurringPayment> result = new ArrayList<>();
		byGroup.forEach((key, occurrences) -> recurring(key, occurrences, months).ifPresent(result::add));
		result.sort(Comparator.comparing(RecurringPayment::typicalAmount).reversed());
		return result;
	}

	private static Optional<RecurringPayment> recurring(String key, List<RecurringCandidate> occurrences,
			List<YearMonth> months) {
		Map<YearMonth, List<RecurringCandidate>> perMonth = new TreeMap<>();
		occurrences.forEach(c -> perMonth.computeIfAbsent(YearMonth.from(c.date()), m -> new ArrayList<>()).add(c));
		if (perMonth.size() < MIN_MONTHS || perMonth.values().stream().anyMatch(l -> l.size() > MAX_PER_MONTH)) {
			return Optional.empty();
		}
		YearMonth first = perMonth.keySet().iterator().next();
		long monthsSinceFirst = months.stream().filter(m -> !m.isBefore(first)).count();
		if (perMonth.size() * 100L < MIN_PRESENCE_PERCENT * monthsSinceFirst) {
			return Optional.empty();
		}
		List<BigDecimal> monthly = perMonth.values()
			.stream()
			.map(l -> l.stream().map(RecurringCandidate::amount).reduce(Money.ZERO, BigDecimal::add))
			.toList();
		BigDecimal typical = median(monthly);
		BigDecimal tolerance = typical.multiply(BigDecimal.valueOf(TOLERANCE_PERCENT))
			.divide(BigDecimal.valueOf(100), Money.SCALE, RoundingMode.HALF_UP);
		boolean stable = monthly.stream().allMatch(v -> v.subtract(typical).abs().compareTo(tolerance) <= 0);
		if (!stable || !sameDayOfMonth(perMonth.values())) {
			return Optional.empty();
		}
		List<RecurringCandidate> ordered = occurrences.stream()
			.sorted(Comparator.comparing(RecurringCandidate::date))
			.toList();
		return Optional.of(new RecurringPayment(key, ordered.getLast(), typical,
				List.copyOf(perMonth.keySet()), ordered, perMonth.size() >= CONFIDENT_MONTHS));
	}

	/** O dia da primeira ocorrência de cada mês, perto do dia típico. */
	private static boolean sameDayOfMonth(Collection<List<RecurringCandidate>> months) {
		List<Integer> days = months.stream()
			.map(l -> l.stream().min(Comparator.comparing(RecurringCandidate::date)).orElseThrow())
			.map(c -> c.date().getDayOfMonth())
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
		return sorted.get(n / 2 - 1).add(sorted.get(n / 2)).divide(BigDecimal.valueOf(2), Money.SCALE, RoundingMode.HALF_UP);
	}
}
