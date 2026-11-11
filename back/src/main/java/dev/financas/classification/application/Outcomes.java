package dev.financas.classification.application;

import org.springframework.stereotype.Component;

import dev.financas.classification.domain.classifier.Classifier;
import dev.financas.classification.domain.payee.Payee;
import dev.financas.classification.domain.payee.PayeeNames;
import dev.financas.classification.domain.rule.Rule;
import dev.financas.history.application.ChangeHistory;
import dev.financas.history.domain.AggregateChange;
import dev.financas.history.domain.AggregateKey;
import dev.financas.ledger.application.LedgerAggregates;
import dev.financas.ledger.domain.transaction.Transaction;

/** Monta o {@link Outcome} de uma decisão: o favorecido pelo nome da tela e a contagem da alteração gravada. */
@Component
public class Outcomes {

	private final ChangeHistory history;

	public Outcomes(ChangeHistory history) {
		this.history = history;
	}

	/**
	 * Quantas transações a alteração mudou além de {@code except} (nula = todas): o que o Desfazer desfaz junto. Sem alteração
	 * (nada mudou, ou a alteração é de fora e ainda não fechou), nenhuma.
	 */
	public int along(Long changeSetId, Long except) {
		if (changeSetId == null) {
			return 0;
		}
		return history.find(changeSetId)
			.map(changeSet -> (int) changeSet.changes()
				.stream()
				.map(AggregateChange::key)
				.filter(key -> LedgerAggregates.TRANSACTION.equals(key.type()))
				.map(AggregateKey::id)
				.filter(id -> except == null || id.longValue() != except.longValue())
				.distinct()
				.count())
			.orElse(0);
	}

	/** O resultado de uma regra gravada, com o favorecido da condição (se houver) pelo nome da tela. */
	public static Outcome rule(Rule rule, Classifier classifier) {
		Long payeeId = rule.when().payeeId();
		return Outcome.rule(rule, payeeId == null ? null : Labels.shownPayee(classifier, payeeId));
	}

	/**
	 * O resultado de uma regra gravada a partir de {@code tx}: se a condição é o favorecido dela, ele vai pelo nome que
	 * a tela da transação mostra (o informado pelo banco escrito como veio, ADR-0046).
	 */
	public static Outcome rule(Rule rule, Classifier classifier, Transaction tx) {
		Long payeeId = rule.when().payeeId();
		boolean ofTx = payeeId != null && classifier.payeeOf(tx).map(Payee::id).filter(payeeId::equals).isPresent();
		return ofTx ? Outcome.rule(rule, payeeName(classifier, tx)) : rule(rule, classifier);
	}

	/** O favorecido de {@code tx} pelo nome que a tela dela mostra; nulo sem nenhum. */
	public static String payeeName(Classifier classifier, Transaction tx) {
		return classifier.payeeNameOf(tx).map(PayeeNames.Shown::name).orElse(null);
	}
}
