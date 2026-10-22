package dev.financas.classification.application.resolution;

import java.util.Optional;

import org.springframework.stereotype.Component;

import dev.financas.classification.application.Reclassifier;
import dev.financas.classification.domain.classifier.Classifier;
import dev.financas.classification.domain.classifier.Resolution;
import dev.financas.classification.domain.payee.CounterpartyNames;
import dev.financas.classification.domain.payee.Payee;
import dev.financas.classification.domain.rule.Rule;
import dev.financas.ledger.application.transaction.TransactionRepository;
import dev.financas.ledger.domain.transaction.ReportedCounterparty;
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
	 * @param genericPayee   o favorecido (ou, sem cadastro, o nome informado) é genérico, como o PIX
	 *                       Marketplace: não guarda categoria padrão
	 */
	public record View(Transaction transaction, Resolution resolution, Long followedRuleId, String groupKey,
			boolean genericPayee) {
	}

	public View of(long transactionId) {
		Transaction tx = transactions.findExisting(transactionId);
		Classifier classifier = reclassifier.classifier();
		return new View(tx, reclassifier.resolutionOf(tx), classifier.followedRule(tx).map(Rule::id).orElse(null),
				classifier.groupKeyOf(tx), isGeneric(tx, classifier));
	}

	private static boolean isGeneric(Transaction tx, Classifier classifier) {
		Optional<Payee> payee = classifier.payeeOf(tx);
		if (payee.isPresent()) {
			return !payee.get().self() && payee.get().isGeneric();
		}
		ReportedCounterparty reported = tx.facts().getFirst().counterparty();
		return reported != null && CounterpartyNames.isGeneric(CounterpartyNames.key(reported.name()));
	}
}
