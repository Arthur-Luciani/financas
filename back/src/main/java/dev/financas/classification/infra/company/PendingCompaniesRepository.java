package dev.financas.classification.infra.company;

import java.time.Clock;
import java.util.List;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import dev.financas.classification.domain.payee.PayeeDocumentAdded;
import dev.financas.history.application.DomainEventPublisher;



/**
 * A tarefa única {@code cnpj-pendentes} (ADR-0045, item 12): na primeira subida depois da atualização, publica
 * {@link PayeeDocumentAdded} para cada CNPJ completo de favorecido que ainda não tem resposta guardada, e grava a tarefa
 * como feita, na mesma transação. Depois disso só o evento de domínio dispara a consulta.
 */
@Repository
public class PendingCompaniesRepository {

	static final String TASK = "cnpj-pendentes";

	private final JdbcClient jdbc;

	private final DomainEventPublisher events;

	private final Clock clock;

	public PendingCompaniesRepository(JdbcClient jdbc, DomainEventPublisher events, Clock clock) {
		this.jdbc = jdbc;
		this.events = events;
		this.clock = clock;
	}

	/**
	 * Publica a consulta dos CNPJs pendentes, uma vez.
	 *
	 * @return quantos eventos publicou; zero se a tarefa já tinha rodado
	 */
	@Transactional
	public int publishOnce() {
		int claimed = jdbc.sql("INSERT INTO one_time_task (name, done_at) VALUES (:name, :at) ON CONFLICT (name) DO NOTHING")
			.param("name", TASK)
			.param("at", clock.instant().toString())
			.update();
		if (claimed == 0) {
			return 0;
		}
		List<Pending> pending = jdbc.sql("""
				SELECT payee_id, value FROM payee_identifier
				WHERE kind = 'DOCUMENT' AND LENGTH(value) = 14 AND value NOT GLOB '*[^0-9]*'
				  AND value NOT IN (SELECT cnpj FROM company)
				ORDER BY value""")
			.query((rs, i) -> new Pending(rs.getLong("payee_id"), rs.getString("value")))
			.list();
		pending.forEach(p -> events.publish(new PayeeDocumentAdded(p.payeeId(), p.cnpj())));
		return pending.size();
	}

	private record Pending(long payeeId, String cnpj) {
	}
}
