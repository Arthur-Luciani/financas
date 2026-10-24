package dev.financas.classification.domain.review;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

/**
 * A marca de revisão (ADR-0033, item 4): a transação saiu da fila por uma decisão da revisão. As que saem
 * juntas numa decisão apontam para a escolhida, que aponta para si mesma; é o que as agrupa (o id do lote
 * só existe depois de gravado, e a marca entra nele para o desfazer levá-la).
 *
 * @param transactionId a transação revisada
 * @param decidedWith   a transação que a revisão escolheu (ela mesma, se foi a escolhida)
 * @param remembered    a decisão foi "Sempre para" o favorecido (guardado: o fora da rotina deixa a escolhida
 *                      manual mesmo assim)
 */
public record ReviewMark(long transactionId, long decidedWith, boolean remembered) {

	/** Como a revisada ficou, para a lista do mês. */
	public enum How {
		/** A escolhida, com "Só esta". */
		ONLY_THIS,
		/** A escolhida, com "Sempre para" o favorecido. */
		PAYEE,
		/** Saiu da fila junto com a escolhida. */
		ALONG
	}

	public ReviewMark {
		if (transactionId <= 0 || decidedWith <= 0) {
			throw new IllegalArgumentException("A marca de revisão precisa de transações gravadas");
		}
		if (transactionId != decidedWith && !remembered) {
			throw new IllegalArgumentException("Só o \"Sempre para\" leva outras transações junto");
		}
	}

	/**
	 * A marca da transação que a revisão escolheu.
	 *
	 * @param remembered com "Sempre para" o favorecido
	 */
	public static ReviewMark chosen(long transactionId, boolean remembered) {
		return new ReviewMark(transactionId, transactionId, remembered);
	}

	/** A marca de outra transação que saiu da fila junto com esta escolhida. */
	public ReviewMark along(long otherId) {
		return new ReviewMark(otherId, decidedWith, remembered);
	}

	/**
	 * As marcas de uma revisada mudada na própria revisão (ADR-0033, item 5): ela passa a ser a escolhida, e
	 * as que foram junto com a mudança ({@code moved}, só com "Sempre para") apontam para ela.
	 *
	 * @param remembered a mudança ficou em "Sempre para" o favorecido
	 * @throws IllegalArgumentException se "Só esta" leva outras junto
	 */
	public static List<ReviewMark> edited(long transactionId, boolean remembered, Collection<Long> moved) {
		ReviewMark chosen = chosen(transactionId, remembered);
		List<ReviewMark> marks = new ArrayList<>(List.of(chosen));
		moved.stream().filter(id -> id != transactionId).distinct().map(chosen::along).forEach(marks::add);
		return List.copyOf(marks);
	}

	/** Saíram da fila na mesma decisão da revisão (a mesma escolhida). */
	public boolean sameDecision(ReviewMark other) {
		return decidedWith == other.decidedWith;
	}

	public boolean isChosen() {
		return transactionId == decidedWith;
	}

	/** Como ficou: a escolhida, "só esta" ou "sempre para"; as outras saíram junto. */
	public How how() {
		if (!isChosen()) {
			return How.ALONG;
		}
		return remembered ? How.PAYEE : How.ONLY_THIS;
	}
}
