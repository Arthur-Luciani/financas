package dev.financas.classification.application.resolution;

import java.util.List;

import org.springframework.stereotype.Component;

import dev.financas.classification.application.Reclassifier;
import dev.financas.classification.domain.classifier.Classifier;
import dev.financas.classification.domain.classifier.Resolution;
import dev.financas.classification.domain.payee.Payee;
import dev.financas.classification.domain.rule.Rule;
import dev.financas.ledger.application.transaction.TransactionRepository;
import dev.financas.ledger.domain.transaction.Transaction;

/** O que o cadastro resolve para uma transação (o gravado), com a regra que a correção edita. */
@Component
public class GetResolutionUseCase {

	private final TransactionRepository transactions;

	private final Reclassifier reclassifier;

	public GetResolutionUseCase(TransactionRepository transactions, Reclassifier reclassifier) {
		this.transactions = transactions;
		this.reclassifier = reclassifier;
	}

	/**
	 * A transação com o que a tela de resolução mostra dela.
	 *
	 * @param followedRuleId a regra que a transação segue na tela (a da conta, senão a do nome, senão a
	 *                       do extraordinário); nula se nenhuma
	 * @param groupKey       a identidade para agrupar o que se repete ({@code rule:7}, {@code payee:3},
	 *                       {@code key:…})
	 * @param ruleAccountId  a conta que as regras dão a ela hoje (a transação pode ter ficado numa de antes;
	 *                       ADR-0033, item 3); nula se nenhuma regra lhe dá conta
	 */
	public record View(Transaction transaction, Resolution resolution, Long followedRuleId, String groupKey,
			Long ruleAccountId) {
	}

	public View of(long transactionId) {
		Transaction tx = transactions.findExisting(transactionId);
		Classifier classifier = reclassifier.classifierFor(List.of(tx));
		return new View(tx, reclassifier.resolutionOf(tx), classifier.followedRule(tx).map(Rule::id).orElse(null),
				classifier.groupKeyOf(tx), classifier.decide(tx)
					.filter(decision -> decision.ruleId() != null)
					.map(decision -> decision.account().id())
					.orElse(null));
	}
}
