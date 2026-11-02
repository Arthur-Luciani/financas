package dev.financas.classification.application.order;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;

import org.springframework.stereotype.Service;

import dev.financas.classification.application.order.OrderExpenses.Expense;
import dev.financas.ledger.application.transaction.TransactionRepository;

/**
 * A cobertura da busca de pedidos (ADR-0042): dos gastos do período, quantos foram buscados, quantos acharam o pedido
 * (e por qual tradutor), quantos ficaram ambíguos ou sem email, a lista dos sem email, os layouts vistos pela primeira
 * vez no período e os emails que um tradutor reconheceu e não leu (por loja).
 */
@Service
public class OrderCoverageUseCase {

	private static final int DEFAULT_DAYS = 30;

	private final TransactionRepository transactions;

	private final OrderSearchRepository results;

	private final LayoutLog layouts;

	private final Clock clock;

	public OrderCoverageUseCase(TransactionRepository transactions, OrderSearchRepository results, LayoutLog layouts,
			Clock clock) {
		this.transactions = transactions;
		this.results = results;
		this.layouts = layouts;
		this.clock = clock;
	}

	/** Um gasto sem email achado. */
	public record WithoutEmail(long id, LocalDate date, BigDecimal value, String name) {
	}

	public record Coverage(LocalDate from, LocalDate to, int searched, int found, Map<String, Integer> byTranslator,
			int ambiguous, int nothing, List<WithoutEmail> withoutEmail, List<LayoutLog.NewLayout> newLayouts,
			Map<String, Integer> unreadByTranslator) {
	}

	/** Sem {@code from} e {@code to}, os últimos 30 dias. */
	public Coverage coverage(LocalDate from, LocalDate to) {
		LocalDate end = to != null ? to : LocalDate.now(clock);
		LocalDate start = from != null ? from : end.minusDays(DEFAULT_DAYS);
		if (start.isAfter(end)) {
			throw new IllegalArgumentException("O início do período vem depois do fim");
		}
		Map<Long, OrderSearchRepository.Row> rows = new HashMap<>();
		results.all().forEach(row -> rows.put(row.transactionId(), row));
		Map<String, Integer> byTranslator = new TreeMap<>();
		List<WithoutEmail> without = new ArrayList<>();
		int searched = 0;
		int found = 0;
		int ambiguous = 0;
		int nothing = 0;
		List<Expense> expenses = transactions.findByPeriod(start, end, null)
			.stream()
			.map(OrderExpenses::of)
			.flatMap(Optional::stream)
			.sorted(Comparator.comparing(Expense::date).thenComparingLong(Expense::id))
			.toList();
		for (Expense expense : expenses) {
			OrderSearchRepository.Row row = rows.get(expense.id());
			if (row == null) {
				continue;
			}
			searched++;
			switch (row.kind()) {
				case FOUND -> {
					found++;
					byTranslator.merge(row.translator(), 1, Integer::sum);
				}
				case AMBIGUOUS -> ambiguous++;
				case NOTHING -> {
					nothing++;
					without.add(new WithoutEmail(expense.id(), expense.date(), expense.value(), expense.name()));
				}
			}
		}
		return new Coverage(start, end, searched, found, byTranslator, ambiguous, nothing, without,
				layouts.newLayouts(start, end), layouts.unreadByStore(start, end));
	}
}
