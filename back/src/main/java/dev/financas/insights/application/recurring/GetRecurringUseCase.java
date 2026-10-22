package dev.financas.insights.application.recurring;

import java.math.BigDecimal;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.springframework.stereotype.Component;

import dev.financas.classification.application.Reclassifier;
import dev.financas.classification.domain.classifier.Classifier;
import dev.financas.classification.domain.payee.CounterpartyNames;
import dev.financas.classification.domain.payee.Payee;
import dev.financas.insights.application.Names;
import dev.financas.insights.application.coverage.CoverageReader;
import dev.financas.insights.domain.coverage.MonthCoverage;
import dev.financas.insights.domain.month.MonthSummary;
import dev.financas.insights.domain.recurring.RecurringCandidate;
import dev.financas.insights.domain.recurring.RecurringOverview;
import dev.financas.ledger.application.account.AccountRepository;
import dev.financas.ledger.application.transaction.TransactionRepository;
import dev.financas.ledger.domain.Money;
import dev.financas.ledger.domain.transaction.ReportedCounterparty;
import dev.financas.ledger.domain.transaction.Transaction;

/**
 * Caso de uso: o que se repete todo mês, visto de um mês (ADR-0007). O que se repete é agrupado pela
 * identidade da classificação ({@link Classifier#groupKeyOf}): a regra que dá nome, o favorecido ou o
 * nome informado. Assim o churrasco para a mesma pessoa não entra no futebol.
 */
@Component
public class GetRecurringUseCase {

	private final TransactionRepository transactions;

	private final AccountRepository accounts;

	private final Reclassifier reclassifier;

	private final Names names;

	private final CoverageReader coverage;

	private final RecurringDismissalRepository dismissals;

	public GetRecurringUseCase(TransactionRepository transactions, AccountRepository accounts,
			Reclassifier reclassifier, Names names, CoverageReader coverage, RecurringDismissalRepository dismissals) {
		this.transactions = transactions;
		this.accounts = accounts;
		this.reclassifier = reclassifier;
		this.names = names;
		this.coverage = coverage;
		this.dismissals = dismissals;
	}

	/**
	 * Monta a visão das recorrentes de um mês de referência.
	 *
	 * @param period o mês de referência; nulo para o último mês com dado (ou o corrente, sem nenhum)
	 */
	public RecurringOverview overview(YearMonth period) {
		MonthCoverage covered = coverage.months();
		YearMonth reference = period != null ? period : covered.last().orElse(YearMonth.from(coverage.today()));
		List<YearMonth> window = RecurringOverview.window(reference, covered);
		if (window.isEmpty()) {
			return RecurringOverview.of(reference, window, List.of(), dismissals.findAll(), Money.ZERO);
		}
		List<Transaction> txs = transactions.findByPeriod(window.getFirst().atDay(1), window.getLast().atEndOfMonth(),
				null);
		Map<Long, String> nameOf = names.of(txs);
		Classifier classifier = reclassifier.classifier();
		List<RecurringCandidate> candidates = new ArrayList<>();
		for (Transaction tx : txs) {
			boolean namedByRule = classifier.matching(tx).stream().anyMatch(rule -> rule.then().title() != null);
			RecurringCandidate.of(tx, classifier.groupKeyOf(tx), isGeneric(tx, classifier), namedByRule,
					MonthSummary.nameOf(tx, nameOf))
				.ifPresent(candidates::add);
		}
		List<Transaction> inReference = txs.stream().filter(tx -> YearMonth.from(tx.date()).equals(reference)).toList();
		BigDecimal dailySpent = covered.hasData(reference)
				? MonthSummary.of(reference, inReference, accounts.findAll(), nameOf).spent().dayToDay() : Money.ZERO;
		return RecurringOverview.of(reference, window, candidates, dismissals.findAll(), dailySpent);
	}

	/** "Não é recorrente": o grupo sai da lista (e volta com {@link #restore}). */
	public void dismiss(String groupKey) {
		dismissals.add(requireKey(groupKey));
	}

	public void restore(String groupKey) {
		dismissals.remove(requireKey(groupKey));
	}

	private static String requireKey(String groupKey) {
		if (groupKey == null || groupKey.isBlank()) {
			throw new IllegalArgumentException("Informe o grupo");
		}
		return groupKey.strip();
	}

	/** O favorecido (ou, sem cadastro, o nome informado) é genérico, como o PIX Marketplace. */
	private static boolean isGeneric(Transaction tx, Classifier classifier) {
		Optional<Payee> payee = classifier.payeeOf(tx);
		if (payee.isPresent()) {
			return payee.get().isGeneric();
		}
		ReportedCounterparty reported = tx.facts().getFirst().counterparty();
		return reported != null && CounterpartyNames.isGeneric(CounterpartyNames.key(reported.name()));
	}
}
