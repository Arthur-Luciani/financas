package dev.financas.insights.application.cycle;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.stereotype.Component;

import dev.financas.classification.application.payee.PayeeRepository;
import dev.financas.classification.application.rule.RuleRepository;
import dev.financas.classification.domain.payee.Payee;
import dev.financas.classification.domain.rule.Rule;
import dev.financas.history.application.ChangeHistory;
import dev.financas.history.domain.ChangeBatch;
import dev.financas.history.domain.ChangeCause;
import dev.financas.insights.domain.cycle.Cycle;
import dev.financas.insights.domain.cycle.Learned;
import dev.financas.insights.domain.cycle.Learning;
import dev.financas.ledger.application.LedgerAggregates;
import dev.financas.ledger.application.transaction.TransactionRepository;

/**
 * Caso de uso: o ciclo do Início (ADR-0027, itens 1 e 3), lido do histórico sem schema próprio. A última
 * novidade é o lote {@code SYNC} mais novo com lançamento de fato novo; o aprendido vem dos lotes de decisão
 * da semana.
 */
@Component
public class GetCycleUseCase {

	/** Quantos lotes de sincronização que mexeram em transações olhar até achar um com novidade. */
	private static final int SYNC_LOOKBACK = 60;

	private final ChangeHistory history;

	private final TransactionRepository transactions;

	private final RuleRepository rules;

	private final PayeeRepository payees;

	private final LastSync lastSync;

	private final Clock clock;

	public GetCycleUseCase(ChangeHistory history, TransactionRepository transactions, RuleRepository rules,
			PayeeRepository payees, LastSync lastSync, Clock clock) {
		this.history = history;
		this.transactions = transactions;
		this.rules = rules;
		this.payees = payees;
		this.lastSync = lastSync;
		this.clock = clock;
	}

	/** O ciclo e tudo o que foi aprendido na semana, do mais novo para o mais velho. */
	public record View(Cycle cycle, List<Item> learned) {
	}

	/**
	 * Um aprendido com o que a tela mostra.
	 *
	 * @param rule      a regra de agora ({@code RULE_*}); nula nos outros
	 * @param payeeName o favorecido da regra, o que ganhou a categoria padrão ou o que ficou ao juntar
	 * @param accountId a categoria da regra ou a categoria padrão; nula se não há
	 */
	public record Item(Learned learned, Rule rule, String payeeName, Long accountId) {
	}

	public View cycle() {
		Instant now = clock.instant();
		Instant synced = lastSync.at().orElse(null);
		Cycle cycle = history.withType(ChangeCause.SYNC, LedgerAggregates.TRANSACTION, SYNC_LOOKBACK)
			.stream()
			.map(summary -> history.find(summary.id()).orElseThrow())
			.filter(Cycle::hasNews)
			.findFirst()
			.map(news -> Cycle.of(news, transactions::findById, synced))
			.orElseGet(() -> Cycle.none(synced));
		List<ChangeBatch> week = history.since(now.minus(Learning.WINDOW), Learning.CAUSES);
		List<Rule> allRules = rules.findAll();
		Map<Long, Rule> rulesById = allRules.stream().collect(Collectors.toMap(Rule::id, Function.identity()));
		List<Payee> allPayees = payees.findAll();
		Map<Long, Payee> payeesById = allPayees.stream().collect(Collectors.toMap(Payee::id, Function.identity()));
		List<Item> items = Learning.of(week, now, allRules, allPayees).stream().map(learned -> switch (learned.kind()) {
			case RULE_NEW, RULE_EDITED -> {
				Rule rule = rulesById.get(learned.id());
				Payee payee = rule.when().payeeId() == null ? null : payeesById.get(rule.when().payeeId());
				yield new Item(learned, rule, payee == null ? null : payee.label(), rule.then().counterAccountId());
			}
			case DEFAULT_CATEGORY -> {
				Payee payee = payeesById.get(learned.id());
				yield new Item(learned, null, payee.label(), payee.defaultAccountId());
			}
			case JOINED -> new Item(learned, null, payeesById.get(learned.id()).label(), null);
		}).toList();
		return new View(cycle, items);
	}
}
