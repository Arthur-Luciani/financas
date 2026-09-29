package dev.financas.application.transaction;

import java.math.BigDecimal;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.stereotype.Component;

import dev.financas.application.category.CategoryRepository;
import dev.financas.domain.category.Category;
import dev.financas.domain.transaction.Transaction;
import dev.financas.domain.transaction.TransactionKind;

/**
 * Caso de uso: o resumo do mes por categoria de topo, com as subcategorias dentro.
 *
 * <ul>
 * <li>Categoria que conta como gasto: entra no gasto (saida soma, entrada - ex.: um
 * reembolso categorizado ali - subtrai).</li>
 * <li>"Nao e gasto" (e subcategorias dela): entradas (menos estornos) vao para
 * {@code income}; o resto (estorno pareado, transferencia propria) fica de fora.</li>
 * <li>Pendente: saidas vao para o grupo "Sem categoria"; entradas pendentes ficam de fora
 * ate serem revisadas.</li>
 * </ul>
 *
 * Categorias arquivadas continuam aparecendo: o historico nao muda por arquivar.
 */
@Component
public class GetMonthSummaryUseCase {

	private static final Comparator<MonthSummary.Totals> BY_TOTAL_DESC = Comparator
		.comparing(MonthSummary.Totals::total)
		.reversed();

	private final TransactionRepository transactionRepository;
	private final CategoryRepository categoryRepository;

	public GetMonthSummaryUseCase(TransactionRepository transactionRepository,
			CategoryRepository categoryRepository) {
		this.transactionRepository = transactionRepository;
		this.categoryRepository = categoryRepository;
	}

	public MonthSummary execute(YearMonth period) {
		Map<Long, Category> categories = categoryRepository.findAll()
			.stream()
			.collect(Collectors.toMap(Category::id, Function.identity()));

		// topo -> (subcategoria ou o proprio topo) -> transacoes
		Map<Long, Map<Long, List<Transaction>>> spending = new LinkedHashMap<>();
		List<Transaction> uncategorized = new ArrayList<>();
		List<Transaction> incomes = new ArrayList<>();
		int pending = 0;

		for (Transaction t : transactionRepository.findByPeriod(period)) {
			if (t.isPending()) {
				pending++;
				if (t.amount().signum() < 0) {
					uncategorized.add(t);
				}
				continue;
			}
			Category category = categories.get(t.categoryId());
			if (category.countsAsSpending()) {
				spending.computeIfAbsent(category.topLevelId(), id -> new LinkedHashMap<>())
					.computeIfAbsent(category.id(), id -> new ArrayList<>())
					.add(t);
			}
			else if (t.amount().signum() > 0 && t.kind() != TransactionKind.PIX_RETURNED) {
				incomes.add(t);
			}
		}

		List<MonthSummary.CategorySpending> groups = new ArrayList<>();
		spending.forEach((topId, byLeaf) -> {
			List<MonthSummary.Part> parts = new ArrayList<>();
			byLeaf.forEach((leafId, txs) -> parts.add(new MonthSummary.Part(
					leafId.equals(topId) ? null : categories.get(leafId), MonthSummary.Totals.of(txs), List.copyOf(txs))));
			parts.sort(Comparator.comparing(MonthSummary.Part::totals, BY_TOTAL_DESC));
			groups.add(group(categories.get(topId), parts));
		});
		if (!uncategorized.isEmpty()) {
			groups.add(group(null, List.of(new MonthSummary.Part(null, MonthSummary.Totals.of(uncategorized),
					List.copyOf(uncategorized)))));
		}
		groups.sort(Comparator.comparing(MonthSummary.CategorySpending::totals, BY_TOTAL_DESC));

		MonthSummary.Totals all = groups.stream()
			.map(MonthSummary.CategorySpending::totals)
			.reduce(MonthSummary.Totals.ZERO, MonthSummary.Totals::plus);
		BigDecimal income = incomes.stream().map(Transaction::amount).reduce(BigDecimal.ZERO, BigDecimal::add);

		return new MonthSummary(period, all.total(), all.totalWithoutExtraordinary(), income, pending, groups,
				incomes);
	}

	private static MonthSummary.CategorySpending group(Category category, List<MonthSummary.Part> parts) {
		MonthSummary.Totals totals = parts.stream()
			.map(MonthSummary.Part::totals)
			.reduce(MonthSummary.Totals.ZERO, MonthSummary.Totals::plus);
		return new MonthSummary.CategorySpending(category, totals, List.copyOf(parts));
	}
}
