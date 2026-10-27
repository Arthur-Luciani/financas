package dev.financas.classification.domain;

import java.util.Collection;
import java.util.List;

import dev.financas.classification.domain.classifier.Classifier;
import dev.financas.classification.domain.payee.Payee;
import dev.financas.classification.domain.payee.Payees;
import dev.financas.classification.domain.rule.Direction;
import dev.financas.classification.domain.rule.PayeeRules;
import dev.financas.classification.domain.rule.Rule;
import dev.financas.ledger.domain.account.Account;

/**
 * O cadastro como a aplicação o grava (ADR-0036): a conta do favorecido é uma regra dele ({@code PayeeRules}),
 * com id e prioridade estáveis, abaixo das que vieram ({@link #PRIORIDADE}).
 */
public final class CadastroComRegras {

	/** O id base das regras de favorecido; cada uma soma o id do favorecido (x3) e a direção. */
	public static final long PRIMEIRO_ID = 900L;

	/** A prioridade base delas, abaixo das regras comuns dos testes. */
	public static final int PRIORIDADE = 1000;

	private CadastroComRegras() {
	}

	/** A regra do favorecido para as duas direções, com id e prioridade estáveis. */
	public static Rule padrao(long payeeId, long accountId) {
		return padrao(payeeId, null, accountId);
	}

	/** A regra do favorecido numa direção ({@code null} = as duas), com id e prioridade estáveis. */
	public static Rule padrao(long payeeId, Direction direction, long accountId) {
		int offset = direction == null ? 0 : direction == Direction.OUT ? 1 : 2;
		return PayeeRules.rule(payeeId, direction, accountId)
			.withId(PRIMEIRO_ID + payeeId * 3 + offset)
			.withPriority(PRIORIDADE + (int) payeeId * 3 + offset);
	}

	public static Classifier classifier(Plano plano, Collection<Payee> payees, Collection<Rule> rules) {
		return classifier(plano, payees, rules, plano.contas());
	}

	public static Classifier classifier(Plano plano, Collection<Payee> payees, Collection<Rule> rules,
			List<Account> contas) {
		return Classifier.of(new Payees(List.copyOf(payees)), List.copyOf(rules), contas);
	}
}
