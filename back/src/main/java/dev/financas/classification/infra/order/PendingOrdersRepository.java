package dev.financas.classification.infra.order;

import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import dev.financas.classification.application.order.OrderSettings;
import dev.financas.history.application.DomainEventPublisher;
import dev.financas.ledger.application.transaction.TransactionRepository;
import dev.financas.ledger.domain.transaction.ExpenseRecorded;
import dev.financas.ledger.domain.transaction.Transaction;

/**
 * A tarefa única {@code pedidos-pendentes} (ADR-0045, item 12): na primeira subida depois da atualização, com o email
 * configurado, publica {@link ExpenseRecorded} para cada gasto confirmado a partir do "desde" que nunca foi buscado, e
 * grava a tarefa como feita, na mesma transação. Sem email configurado, só grava a tarefa: o
 * {@code EmailSinceMovedBack} com "antes" nulo cobre quando ele for configurado.
 */
@Repository
public class PendingOrdersRepository {

	static final String TASK = "pedidos-pendentes";

	private final JdbcClient jdbc;

	private final TransactionRepository transactions;

	private final OrderSettings settings;

	private final DomainEventPublisher events;

	private final Clock clock;

	public PendingOrdersRepository(JdbcClient jdbc, TransactionRepository transactions, OrderSettings settings,
			DomainEventPublisher events, Clock clock) {
		this.jdbc = jdbc;
		this.transactions = transactions;
		this.settings = settings;
		this.events = events;
		this.clock = clock;
	}

	/**
	 * Publica a busca dos gastos pendentes, uma vez.
	 *
	 * @return quantos eventos publicou; zero se a tarefa já tinha rodado
	 */
	@Transactional
	public int publishOnce() {
		int claimed = jdbc.sql("INSERT INTO one_time_task (name, done_at) VALUES (:name, :at) ON CONFLICT (name) DO NOTHING")
			.param("name", TASK)
			.param("at", clock.instant().toString())
			.update();
		if (claimed == 0 || settings.current().isEmpty()) {
			return 0;
		}
		LocalDate since = settings.current().orElseThrow().since();
		Set<Long> searched = Set.copyOf(jdbc.sql("SELECT transaction_id FROM order_search").query(Long.class).list());
		List<Transaction> pending = transactions.findByPeriod(since, LocalDate.now(clock), null)
			.stream()
			.filter(tx -> tx.id() != null && !searched.contains(tx.id()) && tx.isConfirmedExpense())
			.toList();
		for (Transaction tx : pending) {
			events.publish(new ExpenseRecorded(tx.id(), tx.date(), tx.expenseAmount()));
		}
		return pending.size();
	}
}
