package dev.financas.sources.domain.reconciliation;

import dev.financas.sources.domain.snapshot.SourceTransaction;

/** O que a conciliação decidiu para uma transação da fonte ou para um lançamento já conhecido. */
public sealed interface Outcome {

	/** Transação nova: vira uma transação pendente de classificação. */
	record Created(SourceTransaction fact) implements Outcome {
	}

	/** O lançamento de fato passa a dizer o que a fonte diz agora; as decisões ficam. */
	record Revised(long entryId, SourceTransaction fact) implements Outcome {
	}

	/** A fonte diz o mesmo que o lançamento: só o vínculo com o registro de origem. */
	record Unchanged(long entryId, SourceTransaction fact) implements Outcome {
	}

	/**
	 * O lançamento sumiu da fonte: marcado como removido (pode voltar).
	 *
	 * @param joined a transação dele foi juntada: o dinheiro "some" entre as contas, e o usuário
	 *               precisa saber
	 */
	record Removed(long entryId, boolean joined) implements Outcome {
	}
}
