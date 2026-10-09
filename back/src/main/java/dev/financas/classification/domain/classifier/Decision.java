package dev.financas.classification.domain.classifier;

import java.util.Objects;

import dev.financas.ledger.domain.account.Account;
import dev.financas.ledger.domain.transaction.ClassificationSource;

/**
 * O que o cadastro dá a uma transação: a conta de contrapartida, quem decidiu ({@code RULE} ou
 * {@code AUTO}) e se ela é extraordinária.
 *
 * @param ruleId a regra que deu a conta; nulo se veio do favorecido ou do automático
 */
public record Decision(Account account, ClassificationSource source, boolean extraordinary, Long ruleId) {

	public Decision {
		Objects.requireNonNull(account, "account must not be null");
		Objects.requireNonNull(source, "source must not be null");
	}
}
