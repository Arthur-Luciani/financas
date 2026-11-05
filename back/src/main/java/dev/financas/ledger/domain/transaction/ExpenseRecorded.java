package dev.financas.ledger.domain.transaction;

import java.math.BigDecimal;
import java.time.LocalDate;

import org.jspecify.annotations.Nullable;

import dev.financas.history.domain.DomainEvent;

/**
 * A transação passou a ser gasto (ou saída ainda em "A classificar") com o fato confirmado (ADR-0045): chegou assim, foi
 * reclassificada ou foi confirmada pela fonte. A busca do pedido no email reage a ele. Diz o que aconteceu, não o que
 * fazer: o livro não sabe o que é pedido.
 *
 * @param transactionId a transação; nulo até o repositório gravar e preencher
 * @param date          a data da operação
 * @param amount        o valor do fato, positivo
 */
public record ExpenseRecorded(@Nullable Long transactionId, LocalDate date, BigDecimal amount) implements DomainEvent {

	@Override
	public DomainEvent withAggregateId(long id) {
		return new ExpenseRecorded(id, date, amount);
	}
}
