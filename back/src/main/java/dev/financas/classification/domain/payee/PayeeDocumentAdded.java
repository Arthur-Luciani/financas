package dev.financas.classification.domain.payee;

import org.jspecify.annotations.Nullable;

import dev.financas.history.domain.DomainEvent;

/**
 * O favorecido ganhou um CNPJ completo (ADR-0045): a consulta do CNPJ reage a ele. Diz o que aconteceu, não o que fazer:
 * quem decide se consulta é o caso de uso.
 *
 * @param payeeId o favorecido; nulo até o repositório gravar e preencher
 * @param cnpj    o CNPJ, só dígitos
 */
public record PayeeDocumentAdded(@Nullable Long payeeId, String cnpj) implements DomainEvent {

	@Override
	public DomainEvent withAggregateId(long id) {
		return new PayeeDocumentAdded(id, cnpj);
	}
}
