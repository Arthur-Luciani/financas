package dev.financas.ledger.domain.transaction;

import org.jspecify.annotations.Nullable;

import dev.financas.history.domain.DomainEvent;

/**
 * A contraparte de um fato informou um CNPJ completo (ADR-0045, ADR-0046): chegou com a transação nova ou a fonte o
 * trouxe numa revisão. A consulta do CNPJ reage a ele. Diz o que aconteceu, não o que fazer: o livro não sabe o que é
 * empresa.
 *
 * @param transactionId a transação; nulo até o repositório gravar e preencher
 * @param cnpj          o CNPJ, só dígitos (14)
 */
public record CounterpartyDocumentReported(@Nullable Long transactionId, String cnpj) implements DomainEvent {

	@Override
	public DomainEvent withAggregateId(long id) {
		return new CounterpartyDocumentReported(id, cnpj);
	}
}
