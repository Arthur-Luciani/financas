package dev.financas.classification.domain;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

import dev.financas.classification.domain.classifier.Classifier;
import dev.financas.classification.domain.payee.Payee;
import dev.financas.classification.domain.payee.Payees;
import dev.financas.classification.domain.rule.PayeeRules;
import dev.financas.classification.domain.rule.Rule;
import dev.financas.ledger.domain.account.Account;

/**
 * O cadastro como a aplicação o grava (ADR-0036): a categoria padrão e o "sou eu" dos favorecidos já são
 * regras, abaixo das que vieram, com os ids a partir de {@link #PRIMEIRO_ID}.
 */
public final class CadastroComRegras {

	/** O id da primeira regra de favorecido; as seguintes, na ordem dos favorecidos. */
	public static final long PRIMEIRO_ID = 900L;

	private CadastroComRegras() {
	}

	public static Classifier classifier(Plano plano, Collection<Payee> payees, Collection<Rule> rules) {
		return classifier(plano, payees, rules, plano.contas());
	}

	public static Classifier classifier(Plano plano, Collection<Payee> payees, Collection<Rule> rules,
			List<Account> contas) {
		List<Rule> all = new ArrayList<>(rules);
		for (Payee payee : payees) {
			PayeeRules.wanted(payee, plano.proprias.id()).forEach((kind, account) -> {
				int priority = all.stream().mapToInt(Rule::priority).max().orElse(0) + 1;
				all.add(PayeeRules.rule(payee.id(), kind, account).withId(PRIMEIRO_ID + all.size()).withPriority(priority));
			});
		}
		return Classifier.of(new Payees(List.copyOf(payees)), all, contas);
	}
}
