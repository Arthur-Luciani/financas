package dev.financas.classification.infra.payee;

import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.TreeSet;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Component;

import tools.jackson.databind.json.JsonMapper;

import dev.financas.classification.application.ClassificationAggregates;
import dev.financas.classification.domain.Stamp;
import dev.financas.classification.domain.payee.Payee;
import dev.financas.classification.domain.payee.PayeeIdentifier;
import dev.financas.classification.infra.rule.JdbcRuleRepository;
import dev.financas.history.application.TrackedAggregate;
import dev.financas.ledger.application.account.AccountRepository;

/**
 * O favorecido no histórico (ADR-0016). O desfazer recria com o mesmo id e os mesmos
 * identificadores; o favorecido criado só sai se nenhuma regra o usa, e a conta padrão tem de existir.
 */
@Component
public class TrackedPayees implements TrackedAggregate<Payee> {

	private final JdbcPayeeRepository payees;

	private final JdbcRuleRepository rules;

	private final AccountRepository accounts;

	private final JsonMapper json;

	public TrackedPayees(JdbcPayeeRepository payees, JdbcRuleRepository rules,
			@Qualifier("jdbcAccountRepository") AccountRepository accounts, JsonMapper json) {
		this.payees = payees;
		this.rules = rules;
		this.accounts = accounts;
		this.json = json;
	}

	@Override
	public String type() {
		return ClassificationAggregates.PAYEE;
	}

	@Override
	public Optional<Payee> find(long id) {
		return payees.findById(id);
	}

	@Override
	public void restore(List<Payee> states, List<Long> removedIds) {
		for (long id : removedIds) {
			Payee payee = payees.findById(id).orElseThrow();
			if (rules.findAll().stream().anyMatch(rule -> Objects.equals(rule.when().payeeId(), id))) {
				throw new IllegalStateException("\"" + payee.label() + "\" é condição de uma regra e não pode ser apagado");
			}
			payees.delete(id);
		}
		for (Payee state : states) {
			if (state.defaultAccountId() != null && accounts.findById(state.defaultAccountId()).isEmpty()) {
				throw new IllegalStateException(
						"A conta " + state.defaultAccountId() + " não existe mais: refaça antes o lote que a criou");
			}
			payees.releaseIdentifiersFor(state);
			payees.save(state);
		}
	}

	@Override
	public String toSnapshot(Payee state) {
		return json.writeValueAsString(PayeeSnapshot.of(state));
	}

	@Override
	public Payee fromSnapshot(String snapshot) {
		return json.readValue(snapshot, PayeeSnapshot.class).toDomain();
	}

	/** O favorecido como fica no histórico; as fotografias de antes das datas vêm sem elas. */
	record PayeeSnapshot(Long id, String nickname, Long defaultAccountId, boolean self,
			List<IdentifierSnapshot> identifiers, Instant createdAt, Instant updatedAt) {

		static PayeeSnapshot of(Payee p) {
			Stamp stamp = p.stamp();
			return new PayeeSnapshot(p.id(), p.nickname(), p.defaultAccountId(), p.self(),
					p.identifiers().stream().map(i -> new IdentifierSnapshot(i.kind(), i.value())).toList(),
					stamp == null ? null : stamp.createdAt(), stamp == null ? null : stamp.updatedAt());
		}

		Payee toDomain() {
			return new Payee(id, new TreeSet<>(
					identifiers.stream().map(i -> new PayeeIdentifier(i.kind(), i.value())).toList()), nickname,
					defaultAccountId, self, updatedAt == null ? null : new Stamp(createdAt, updatedAt));
		}
	}

	record IdentifierSnapshot(PayeeIdentifier.Kind kind, String value) {
	}
}
