package dev.financas.classification.domain.review;

import dev.financas.ledger.domain.transaction.ClassificationSource;

/**
 * A marca de revisão (ADR-0033, item 4): a transação saiu da fila por uma decisão da revisão. As que saem
 * juntas numa decisão apontam para a escolhida, que aponta para si mesma; é o que as agrupa (o id do lote
 * só existe depois de gravado, e a marca entra nele para o desfazer levá-la).
 *
 * @param transactionId a transação revisada
 * @param decidedWith   a transação que a revisão escolheu (ela mesma, se foi a escolhida)
 */
public record ReviewMark(long transactionId, long decidedWith) {

	/** Como a revisada ficou, para a lista do mês. */
	public enum How {
		/** A escolhida, classificada à mão: "só esta". */
		ONLY_THIS,
		/** A escolhida, que segue a categoria padrão do favorecido: "sempre para …". */
		PAYEE,
		/** Saiu da fila junto com a escolhida. */
		ALONG
	}

	public ReviewMark {
		if (transactionId <= 0 || decidedWith <= 0) {
			throw new IllegalArgumentException("A marca de revisão precisa de transações gravadas");
		}
	}

	/** A marca da transação que a revisão escolheu. */
	public static ReviewMark chosen(long transactionId) {
		return new ReviewMark(transactionId, transactionId);
	}

	/** A marca de outra transação que saiu da fila junto com esta escolhida. */
	public ReviewMark along(long otherId) {
		return new ReviewMark(otherId, decidedWith);
	}

	public boolean isChosen() {
		return transactionId == decidedWith;
	}

	/**
	 * Como ficou, pelo estado de hoje da transação: a escolhida à mão é "só esta"; pelo cadastro, "sempre
	 * para"; as outras saíram junto.
	 */
	public How how(ClassificationSource source) {
		if (!isChosen()) {
			return How.ALONG;
		}
		return source == ClassificationSource.MANUAL ? How.ONLY_THIS : How.PAYEE;
	}
}
