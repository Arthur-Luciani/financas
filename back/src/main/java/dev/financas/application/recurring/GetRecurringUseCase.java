package dev.financas.application.recurring;

import java.math.BigDecimal;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.stereotype.Component;

import dev.financas.application.category.CategoryRepository;
import dev.financas.application.payee.PayeeRepository;
import dev.financas.application.statement.StatementRepository;
import dev.financas.application.transaction.GetMonthSummaryUseCase;
import dev.financas.application.transaction.TransactionRepository;
import dev.financas.domain.category.Category;
import dev.financas.domain.payee.PayeeBook;
import dev.financas.domain.recurring.RecurringDetector;
import dev.financas.domain.recurring.RecurringPayment;
import dev.financas.domain.statement.Statement;
import dev.financas.domain.transaction.Counterparty;
import dev.financas.domain.transaction.Transaction;

/**
 * Caso de uso: o que se repete todo mes, visto a partir de um mes.
 *
 * Candidatas a recorrente: saidas do dia a dia - gasto categorizado ou pendente, sem
 * extraordinarios, sem "nao e gasto" e sem favorecido generico (PIX Marketplace), a nao
 * ser que uma regra do favorecido de nome a ela. Pix para pessoa entra: aluguel ou
 * mensalidade paga a uma pessoa e recorrente de verdade.
 *
 * O que se repete e agrupado pela identidade de classificacao (ADR-0008, item 7): a regra
 * que da nome ("Futebol"), o favorecido cadastrado (junta os nomes do extrato) ou a chave.
 * Assim o churrasco para a mesma pessoa nao entra no futebol.
 * A janela sao os ultimos {@value #WINDOW} meses importados ate o mes de referencia.
 */
@Component
public class GetRecurringUseCase {

	static final int WINDOW = 6;

	private final StatementRepository statementRepository;
	private final TransactionRepository transactionRepository;
	private final CategoryRepository categoryRepository;
	private final IgnoredRecurringRepository ignoredRepository;
	private final GetMonthSummaryUseCase monthSummary;
	private final PayeeRepository payeeRepository;

	public GetRecurringUseCase(StatementRepository statementRepository, TransactionRepository transactionRepository,
			CategoryRepository categoryRepository, IgnoredRecurringRepository ignoredRepository,
			GetMonthSummaryUseCase monthSummary, PayeeRepository payeeRepository) {
		this.statementRepository = statementRepository;
		this.transactionRepository = transactionRepository;
		this.categoryRepository = categoryRepository;
		this.ignoredRepository = ignoredRepository;
		this.monthSummary = monthSummary;
		this.payeeRepository = payeeRepository;
	}

	/** @param period mes de referencia; nulo para o ultimo mes importado */
	public RecurringOverview execute(YearMonth period) {
		TreeSet<YearMonth> imported = statementRepository.findAll()
			.stream()
			.map(Statement::period)
			.collect(Collectors.toCollection(TreeSet::new));
		YearMonth reference = period != null ? period : imported.isEmpty() ? YearMonth.now() : imported.last();
		List<YearMonth> window = new ArrayList<>(imported.headSet(reference, true).descendingSet());
		window = new ArrayList<>(window.subList(0, Math.min(WINDOW, window.size())));
		window.sort(null);

		Map<Long, Category> categories = categoryRepository.findAll()
			.stream()
			.collect(Collectors.toMap(Category::id, Function.identity()));
		PayeeBook book = payeeRepository.book();
		List<Transaction> candidates = new ArrayList<>();
		for (YearMonth month : window) {
			transactionRepository.findByPeriod(month)
				.stream()
				.filter(t -> isCandidate(t, categories, book))
				.forEach(candidates::add);
		}

		Set<String> ignoredKeys = ignoredRepository.findAll();
		List<RecurringOverview.Item> items = new ArrayList<>();
		List<RecurringPayment> ignored = new ArrayList<>();
		for (RecurringPayment p : RecurringDetector.detect(candidates, window, book::groupKeyOf)) {
			if (ignoredKeys.contains(p.groupKey())) {
				ignored.add(p);
				continue;
			}
			List<Transaction> inReference = p.occurrences()
				.stream()
				.filter(t -> YearMonth.from(t.date()).equals(reference))
				.toList();
			items.add(new RecurringOverview.Item(p,
					inReference.isEmpty() ? null
							: inReference.stream().map(t -> t.amount().negate()).reduce(BigDecimal.ZERO, BigDecimal::add),
					inReference.isEmpty() ? null : inReference.getLast().date()));
		}

		BigDecimal committed = items.stream()
			.map(i -> i.payment().typicalAmount())
			.reduce(BigDecimal.ZERO, BigDecimal::add);
		BigDecimal dailySpent = imported.contains(reference)
				? monthSummary.execute(reference).spentWithoutExtraordinary() : BigDecimal.ZERO;
		return new RecurringOverview(reference, window, items, ignored, committed, dailySpent);
	}

	private static boolean isCandidate(Transaction t, Map<Long, Category> categories, PayeeBook book) {
		if (t.amount().signum() >= 0 || t.extraordinary() || t.counterpartyKey() == null) {
			return false;
		}
		if (Counterparty.isGeneric(t.counterpartyKey()) && !book.hasNamingRule(t)) {
			return false;
		}
		return t.isPending() || categories.get(t.categoryId()).countsAsSpending();
	}
}
