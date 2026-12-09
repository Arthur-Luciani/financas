package dev.financas.classification.infra.rule;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Component;

import tools.jackson.databind.json.JsonMapper;

import dev.financas.classification.application.ClassificationAggregates;
import dev.financas.classification.domain.Stamp;
import dev.financas.classification.domain.rule.Direction;
import dev.financas.classification.domain.rule.Rule;
import dev.financas.classification.domain.rule.TextMatch;
import dev.financas.classification.infra.payee.JdbcPayeeRepository;
import dev.financas.history.application.TrackedAggregate;
import dev.financas.ledger.application.account.AccountRepository;
import dev.financas.ledger.domain.transaction.Channel;

/**
 * A regra no histórico (ADR-0012, item 8; ADR-0016), inclusive a posição. O desfazer recria com o
 * mesmo id; o favorecido e as contas da regra têm de existir.
 */
@Component
public class TrackedRules implements TrackedAggregate<Rule> {

	private final JdbcRuleRepository rules;

	private final JdbcPayeeRepository payees;

	private final AccountRepository accounts;

	private final JsonMapper json;

	public TrackedRules(JdbcRuleRepository rules, JdbcPayeeRepository payees,
			@Qualifier("jdbcAccountRepository") AccountRepository accounts, JsonMapper json) {
		this.rules = rules;
		this.payees = payees;
		this.accounts = accounts;
		this.json = json;
	}

	@Override
	public String type() {
		return ClassificationAggregates.RULE;
	}

	@Override
	public Map<Long, Rule> findByIds(Collection<Long> ids) {
		Map<Long, Rule> found = new HashMap<>();
		rules.findByIds(ids).forEach(rule -> found.put(rule.id(), rule));
		return found;
	}

	/** O favorecido e as contas de todas as regras que voltam conferidos numa leitura cada (#565). */
	@Override
	public void restore(List<Rule> states, List<Long> removedIds) {
		removedIds.forEach(rules::delete);
		Set<Long> payeeIds = new HashSet<>();
		for (Rule state : states) {
			if (state.when().payeeId() != null) {
				payeeIds.add(state.when().payeeId());
			}
		}
		Set<Long> accountIds = accountIdsOf(states);
		Set<Long> existingPayees = new HashSet<>();
		if (!payeeIds.isEmpty()) {
			payees.findByIds(payeeIds).forEach(payee -> existingPayees.add(payee.id()));
		}
		Set<Long> existingAccounts = new HashSet<>();
		if (!accountIds.isEmpty()) {
			accounts.findByIds(accountIds).forEach(account -> existingAccounts.add(account.id()));
		}
		for (Rule state : states) {
			Long payeeId = state.when().payeeId();
			if (payeeId != null && !existingPayees.contains(payeeId)) {
				throw new IllegalStateException("O favorecido " + payeeId + " não existe mais: refaça antes a alteração que o criou");
			}
			for (Long accountId : new Long[] { state.when().accountId(), state.then().counterAccountId() }) {
				if (accountId != null && !existingAccounts.contains(accountId)) {
					throw new IllegalStateException(
							"A conta " + accountId + " não existe mais: refaça antes a alteração que a criou");
				}
			}
			rules.save(state);
		}
	}

	/**
	 * As contas de todas as regras que o desfazer vai restaurar, numa leitura: os trechos de regra entre os de
	 * favorecido (juntar, separar) as conferem sem ler cada um as suas (#565, etapa 7). Só vale dentro da transação do
	 * desfazer ({@code UndoChangeSetUseCase.execute}): é a peça do ADR-0053 que guarda o que se leu aqui para o
	 * {@link #restore}; sem transação, seria uma leitura a mais.
	 */
	@Override
	public void prepare(List<Rule> states) {
		Set<Long> accountIds = accountIdsOf(states);
		if (!accountIds.isEmpty()) {
			accounts.findByIds(accountIds);
		}
	}

	private static Set<Long> accountIdsOf(List<Rule> states) {
		Set<Long> accountIds = new HashSet<>();
		for (Rule state : states) {
			for (Long accountId : new Long[] { state.when().accountId(), state.then().counterAccountId() }) {
				if (accountId != null) {
					accountIds.add(accountId);
				}
			}
		}
		return accountIds;
	}

	@Override
	public String toSnapshot(Rule state) {
		return json.writeValueAsString(RuleSnapshot.of(state));
	}

	@Override
	public Rule fromSnapshot(String snapshot) {
		return json.readValue(snapshot, RuleSnapshot.class).toDomain();
	}

	/** A regra como fica no histórico, plana; as fotografias de antes das datas vêm sem elas. */
	record RuleSnapshot(Long id, int priority, boolean enabled, Long payeeId, TextMatch.Op counterpartyOp,
			String counterpartyText, TextMatch.Op descriptionOp, String descriptionText, Set<Channel> channels,
			Direction direction, BigDecimal amountMin, BigDecimal amountMax, Integer dayMin, Integer dayMax,
			Long accountId, String document, String title, Long counterAccountId, boolean extraordinary,
			Instant createdAt, Instant updatedAt) {

		static RuleSnapshot of(Rule r) {
			Rule.Conditions w = r.when();
			TextMatch c = w.counterparty();
			TextMatch d = w.description();
			return new RuleSnapshot(r.id(), r.priority(), r.enabled(), w.payeeId(), c == null ? null : c.op(),
					c == null ? null : c.text(), d == null ? null : d.op(), d == null ? null : d.text(), w.channels(),
					w.direction(), w.amountMin(), w.amountMax(), w.dayMin(), w.dayMax(), w.accountId(), w.document(),
					r.then().title(), r.then().counterAccountId(), r.then().extraordinary(),
					r.stamp() == null ? null : r.stamp().createdAt(), r.stamp() == null ? null : r.stamp().updatedAt());
		}

		Rule toDomain() {
			return new Rule(id, priority, enabled,
					new Rule.Conditions(payeeId, TextMatch.of(counterpartyOp, counterpartyText),
							TextMatch.of(descriptionOp, descriptionText), channels, direction, amountMin, amountMax,
							dayMin, dayMax, accountId, document),
					new Rule.Actions(title, counterAccountId, extraordinary),
					updatedAt == null ? null : new Stamp(createdAt, updatedAt));
		}
	}
}
