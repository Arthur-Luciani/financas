package dev.financas.classification.domain.order;

/** O resultado da busca do email de um gasto: achou o pedido, nada, ou mais de um pedido servia. */
public sealed interface SearchOutcome {

	record Found(ReadOrder read) implements SearchOutcome {
	}

	record Nothing() implements SearchOutcome {
	}

	record Ambiguous() implements SearchOutcome {
	}
}
