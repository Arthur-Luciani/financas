package dev.financas.classification.infra.company;

import java.time.Clock;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import dev.financas.classification.domain.payee.PayeeDocumentAdded;
import dev.financas.history.application.DomainEventPublisher;
import dev.financas.ledger.domain.transaction.CounterpartyDocumentReported;
import dev.financas.ledger.domain.transaction.ReportedCounterparty;

/**
 * A tarefa única {@code cnpj-pendentes} (ADR-0045, item 12): na primeira subida depois da atualização, publica
 * {@link PayeeDocumentAdded} para cada CNPJ completo de favorecido que ainda não tem resposta guardada, e grava a tarefa
 * como feita, na mesma transação. Depois disso só o evento de domínio dispara a consulta.
 */
@Repository
public class PendingCompaniesRepository {

	static final String TASK = "cnpj-pendentes";

	static final String COUNTERPARTY_TASK = "cnpj-contrapartes";

	static final String ACTIVITY_TASK = "cnpj-ramo";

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

	/**
	 * A tarefa única {@code cnpj-contrapartes} (ADR-0046): publica {@link CounterpartyDocumentReported} para cada CNPJ
	 * completo informado pela contraparte de um fato do livro que ainda não tem resposta guardada (um evento por CNPJ, com
	 * a primeira transação que o trouxe), e grava a tarefa como feita, na mesma transação.
	 *
	 * @return quantos eventos publicou; zero se a tarefa já tinha rodado
	 */
	@Transactional
	public int publishCounterpartiesOnce() {
		int claimed = jdbc.sql("INSERT INTO one_time_task (name, done_at) VALUES (:name, :at) ON CONFLICT (name) DO NOTHING")
			.param("name", COUNTERPARTY_TASK)
			.param("at", clock.instant().toString())
			.update();
		if (claimed == 0) {
			return 0;
		}
		// o documento vem como a fonte o informou (com ou sem pontuação): normaliza aqui, um evento por CNPJ
		Map<String, Long> firstTransaction = new TreeMap<>();
		jdbc.sql("""
				SELECT counterparty_document AS document, MIN(transaction_id) AS transaction_id FROM entry
				WHERE role = 'FACT' AND status <> 'REMOVED' AND counterparty_document IS NOT NULL
				GROUP BY counterparty_document ORDER BY transaction_id""")
			.query((rs, i) -> new Reported(rs.getLong("transaction_id"), rs.getString("document")))
			.list()
			.forEach(r -> {
				String digits = ReportedCounterparty.completeCnpj(r.cnpj());
				if (digits != null) {
					firstTransaction.merge(digits, r.transactionId(), Math::min);
				}
			});
		Set<String> consulted = Set.copyOf(jdbc.sql("SELECT cnpj FROM company").query(String.class).list());
		List<Reported> reported = firstTransaction.entrySet()
			.stream()
			.filter(e -> !consulted.contains(e.getKey()))
			.map(e -> new Reported(e.getValue(), e.getKey()))
			.toList();
		reported.forEach(r -> events.publish(new CounterpartyDocumentReported(r.transactionId(), r.cnpj())));
		return reported.size();
	}

	/**
	 * A tarefa única {@code cnpj-ramo} (ADR-0046, item 5): a ficha da empresa mostra o ramo, que as respostas guardadas
	 * antes dela não têm. Publica {@link CounterpartyDocumentReported} para cada empresa achada sem a descrição, para a
	 * consulta rodar de novo uma vez, e grava a tarefa como feita, na mesma transação.
	 *
	 * @return quantos eventos publicou; zero se a tarefa já tinha rodado
	 */
	@Transactional
	public int publishActivityOnce() {
		int claimed = jdbc.sql("INSERT INTO one_time_task (name, done_at) VALUES (:name, :at) ON CONFLICT (name) DO NOTHING")
			.param("name", ACTIVITY_TASK)
			.param("at", clock.instant().toString())
			.update();
		if (claimed == 0) {
			return 0;
		}
		List<String> cnpjs = jdbc.sql("SELECT cnpj FROM company WHERE found = 1 AND cnae_description IS NULL ORDER BY cnpj")
			.query(String.class)
			.list();
		cnpjs.forEach(cnpj -> events.publish(new CounterpartyDocumentReported(null, cnpj)));
		return cnpjs.size();
	}

	private record Reported(long transactionId, String cnpj) {
	}

	private record Pending(long payeeId, String cnpj) {
	}
}
