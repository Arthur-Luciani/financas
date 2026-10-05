package dev.financas.application.trend;

import java.math.BigDecimal;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;

import org.springframework.stereotype.Component;

import dev.financas.application.statement.StatementRepository;
import dev.financas.application.transaction.GetMonthSummaryUseCase;
import dev.financas.application.transaction.MonthSummary;
import dev.financas.application.transaction.MonthSummary.Totals;
import dev.financas.domain.category.Category;
import dev.financas.domain.statement.Statement;
import dev.financas.domain.transaction.Resolution;
import dev.financas.domain.transaction.Transaction;

/**
 * Caso de uso: o gasto numa janela de meses (ADR-0013). Cada mes e o resumo do Mes
 * ({@link GetMonthSummaryUseCase}), entao os numeros sao sempre os mesmos das duas telas. A
 * janela nao comeca antes do primeiro extrato importado.
 */
@Component
public class GetTrendsUseCase {

	/** O maior numero de meses numa janela. */
	public static final int MAX_MONTHS = 12;

	private static final Comparator<Totals> BY_TOTAL_DESC = Comparator.comparing(Totals::total).reversed();

	private final StatementRepository statementRepository;
	private final GetMonthSummaryUseCase monthSummary;

	public GetTrendsUseCase(StatementRepository statementRepository, GetMonthSummaryUseCase monthSummary) {
		this.statementRepository = statementRepository;
		this.monthSummary = monthSummary;
	}

	/**
	 * @param to     o ultimo mes da janela; nulo para o ultimo mes importado
	 * @param months quantos meses (de 1 a {@value #MAX_MONTHS})
	 */
	public Trends execute(YearMonth to, int months) {
		if (months < 1 || months > MAX_MONTHS) {
			throw new IllegalArgumentException("A janela vai de 1 a " + MAX_MONTHS + " meses");
		}
		TreeSet<YearMonth> imported = statementRepository.findAll()
			.stream()
			.map(Statement::period)
			.collect(Collectors.toCollection(TreeSet::new));
		if (imported.isEmpty()) {
			return new Trends(to != null ? to : YearMonth.now(), List.of(), List.of());
		}
		YearMonth end = to != null ? to : imported.last();
		YearMonth start = end.minusMonths(months - 1);
		if (start.isBefore(imported.first())) {
			start = imported.first().isAfter(end) ? end : imported.first();
		}
		List<YearMonth> window = new ArrayList<>();
		for (YearMonth m = start; !m.isAfter(end); m = m.plusMonths(1)) {
			window.add(m);
		}

		List<Trends.Month> monthList = new ArrayList<>();
		Map<Long, CategoryAcc> byCategory = new LinkedHashMap<>();
		for (int i = 0; i < window.size(); i++) {
			YearMonth period = window.get(i);
			if (!imported.contains(period)) {
				monthList.add(new Trends.Month(period, false, 0, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO));
				continue;
			}
			MonthSummary summary = monthSummary.execute(period);
			monthList.add(new Trends.Month(period, true, summary.pendingCount(), summary.spent(),
					summary.spentWithoutExtraordinary(), summary.income()));
			for (MonthSummary.CategorySpending group : summary.categories()) {
				Long topId = group.category() == null ? null : group.category().id();
				CategoryAcc acc = byCategory.computeIfAbsent(topId, id -> new CategoryAcc(group.category(), window.size()));
				acc.values[i] = group.totals();
				for (MonthSummary.Part part : group.parts()) {
					Long partId = part.subcategory() == null ? null : part.subcategory().id();
					acc.parts.computeIfAbsent(partId, id -> new PartAcc(part.subcategory(), window.size())).values[i] = part
						.totals();
					part.transactions().forEach(t -> acc.payee(t).add(t, period));
				}
			}
		}

		List<Trends.CategoryTrend> categories = byCategory.values()
			.stream()
			.sorted(Comparator.comparing((CategoryAcc a) -> a.category == null)
				.thenComparing(a -> sum(a.values), BY_TOTAL_DESC))
			.map(a -> a.toTrend(monthList))
			.toList();
		return new Trends(end, monthList, categories);
	}

	/** Mes com extrato e sem gasto vira zero; mes sem extrato fica nulo. */
	private static List<Totals> filled(Totals[] values, List<Trends.Month> months) {
		List<Totals> result = new ArrayList<>(values.length);
		for (int i = 0; i < values.length; i++) {
			result.add(values[i] != null ? values[i] : months.get(i).imported() ? Totals.ZERO : null);
		}
		return result;
	}

	private static Totals sum(Totals[] values) {
		return Arrays.stream(values).filter(Objects::nonNull).reduce(Totals.ZERO, Totals::plus);
	}

	private static final class CategoryAcc {

		private final Category category;
		private final Totals[] values;
		private final Map<Long, PartAcc> parts = new LinkedHashMap<>();
		private final Map<String, PayeeAcc> payees = new LinkedHashMap<>();

		CategoryAcc(Category category, int size) {
			this.category = category;
			this.values = new Totals[size];
		}

		/** O favorecido gravado na transacao; sem cadastro, o nome do extrato. */
		PayeeAcc payee(Transaction t) {
			Resolution r = t.resolution();
			Long payeeId = r == null ? null : r.payeeId();
			String name = r == null ? t.originalName() : r.payeeName();
			return payees.computeIfAbsent(payeeId != null ? "payee:" + payeeId : "name:" + name,
					k -> new PayeeAcc(payeeId, name));
		}

		Trends.CategoryTrend toTrend(List<Trends.Month> months) {
			List<Trends.PartTrend> partTrends = parts.values()
				.stream()
				.sorted(Comparator.comparing((PartAcc p) -> sum(p.values), BY_TOTAL_DESC))
				.map(p -> new Trends.PartTrend(p.subcategory, filled(p.values, months)))
				.toList();
			List<Trends.PayeeTrend> payeeTrends = payees.values()
				.stream()
				.map(PayeeAcc::toTrend)
				.sorted(Comparator.comparing(Trends.PayeeTrend::total, BY_TOTAL_DESC))
				.toList();
			return new Trends.CategoryTrend(category, filled(values, months), partTrends, payeeTrends);
		}
	}

	private static final class PartAcc {

		private final Category subcategory;
		private final Totals[] values;

		PartAcc(Category subcategory, int size) {
			this.subcategory = subcategory;
			this.values = new Totals[size];
		}
	}

	private static final class PayeeAcc {

		private final Long payeeId;
		private final String name;
		private final List<Transaction> transactions = new ArrayList<>();
		private final Set<YearMonth> months = new HashSet<>();

		PayeeAcc(Long payeeId, String name) {
			this.payeeId = payeeId;
			this.name = name;
		}

		void add(Transaction t, YearMonth period) {
			transactions.add(t);
			months.add(period);
		}

		Trends.PayeeTrend toTrend() {
			return new Trends.PayeeTrend(payeeId, name, Totals.of(transactions), months.size());
		}
	}
}
