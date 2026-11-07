package dev.financas.boot.infra.events;

import java.math.BigDecimal;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;

import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

import dev.financas.boot.application.background.BackgroundPublications;
import dev.financas.boot.infra.events.SqliteEventPublicationRepository.FailedRow;
import dev.financas.classification.domain.order.EmailSinceMovedBack;
import dev.financas.classification.domain.order.OrderFound;
import dev.financas.classification.domain.payee.PayeeDocumentAdded;
import dev.financas.ledger.domain.transaction.CounterpartyDocumentReported;
import dev.financas.ledger.domain.transaction.ExpenseRecorded;

/** As publicações que falharam, lidas do registro e traduzidas para a tela "Em segundo plano" (ADR-0045). */
@Component
class EventBackgroundPublications implements BackgroundPublications {

	private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("dd/MM/yyyy");

	private final SqliteEventPublicationRepository repository;

	private final EventRetry retry;

	EventBackgroundPublications(SqliteEventPublicationRepository repository, EventRetry retry) {
		this.repository = repository;
		this.retry = retry;
	}

	@Override
	public List<Failure> failures() {
		return repository.failed().stream().map(EventBackgroundPublications::failure).toList();
	}

	@Override
	public int retryParked() {
		return retry.retryParked();
	}

	private static Failure failure(FailedRow row) {
		boolean parked = row.nextRetryAt() == null && row.itemFailures() >= EventRetry.ITEM_FAILURE_LIMIT;
		State state = parked ? State.PARKED : row.source() ? State.WAITING_SOURCE : State.RETRYING;
		String listener = row.listenerId();
		String work;
		@Nullable String source;
		if (listener.contains("ConsultCompanyOnDocumentAdded") || listener.contains("ConsultCompanyOnDocumentReported")) {
			work = "Consulta de CNPJ";
			source = "BrasilAPI";
		}
		else if (listener.contains("SearchOrderOnExpenseRecorded")) {
			work = "Busca do pedido";
			source = "Gmail ou Ollama";
		}
		else if (listener.contains("SearchOrdersOnSinceMovedBack")) {
			work = "Busca dos pedidos do período";
			source = "Gmail ou Ollama";
		}
		else if (listener.contains("ApplyOrderNameOnOrderFound")) {
			work = "Nome do pedido";
			source = null;
		}
		else {
			work = listener;
			source = null;
		}
		return new Failure(row.id().toString(), work, subject(row.event()), row.error(), state, source,
				row.sourceFailures() + row.itemFailures(), row.nextRetryAt());
	}

	private static String subject(Object event) {
		return switch (event) {
			case PayeeDocumentAdded added -> "CNPJ " + added.cnpj();
			case CounterpartyDocumentReported reported -> "CNPJ " + reported.cnpj() + (reported.transactionId() == null ? "" : ", transação " + reported.transactionId());
			case ExpenseRecorded expense -> "Transação " + expense.transactionId() + ", " + expense.date().format(DAY)
					+ ", " + money(expense.amount());
			case OrderFound found -> "Transação " + found.transactionId();
			case EmailSinceMovedBack moved -> "Período desde " + moved.after().format(DAY);
			default -> event.getClass().getSimpleName();
		};
	}

	private static String money(BigDecimal amount) {
		return "R$ " + String.format(Locale.of("pt", "BR"), "%,.2f", amount);
	}
}
