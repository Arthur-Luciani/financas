package dev.financas.boot.infra.events;

import java.util.Optional;

import org.springframework.stereotype.Component;

import dev.financas.boot.application.background.BackgroundPublications.State;
import dev.financas.classification.application.order.OrderSearchWaits;
import dev.financas.ledger.domain.transaction.ExpenseRecorded;

/**
 * As buscas do pedido que esperam a fonte, lidas do registro de publicações (#550): a publicação do
 * {@code ExpenseRecorded} para a busca do pedido, ainda incompleta, cuja última falha foi a fonte fora. Quando a busca
 * feita pela pessoa dá certo, elas são reenviadas na hora, pelo {@link EventRetry}.
 */
@Component
class EventOrderSearchWaits implements OrderSearchWaits {

	private final SqliteEventPublicationRepository repository;

	private final EventRetry retry;

	EventOrderSearchWaits(SqliteEventPublicationRepository repository, EventRetry retry) {
		this.repository = repository;
		this.retry = retry;
	}

	@Override
	public Optional<String> waitingSource(long transactionId) {
		return repository.failedOf(EventBackgroundPublications.ORDER_SEARCH)
			.stream()
			.filter(row -> row.event() instanceof ExpenseRecorded expense && Long.valueOf(transactionId).equals(expense.transactionId()))
			.filter(row -> EventBackgroundPublications.state(row) == State.WAITING_SOURCE)
			.map(SqliteEventPublicationRepository.FailedRow::error)
			.reduce((first, last) -> last);
	}

	@Override
	public void sourceIsBack() {
		retry.sourceIsBackFor(EventBackgroundPublications.ORDER_SEARCH);
	}
}
