package dev.financas.boot.infra.events;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeFormatterBuilder;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.modulith.events.EventPublication.Status;
import org.springframework.modulith.events.core.EventPublicationRepository;
import org.springframework.modulith.events.core.EventSerializer;
import org.springframework.modulith.events.core.PublicationTargetIdentifier;
import org.springframework.modulith.events.core.TargetEventPublication;
import org.springframework.stereotype.Repository;

/**
 * O {@link EventPublicationRepository} do núcleo do Spring Modulith sobre a tabela {@code event_publication} do SQLite
 * (ADR-0045; o módulo JDBC do Modulith recusa o SQLite). O id (UUID) e as datas ficam em texto, como no resto do banco.
 *
 * Além da interface do Modulith, guarda o que o {@link EventRetry} precisa: o motivo da última falha, as contagens por
 * tipo de falha e quando reenviar.
 */
@Repository
class SqliteEventPublicationRepository implements EventPublicationRepository {

	/** As datas em texto de largura fixa, que ordena como texto. */
	private static final DateTimeFormatter INSTANT = new DateTimeFormatterBuilder().appendInstant(9).toFormatter();

	private static final String COLUMNS = "id, listener_id, event_type, serialized_event, publication_date, "
			+ "completion_date, status, completion_attempts, last_resubmission_date";

	private final JdbcClient jdbc;

	private final EventSerializer serializer;

	private volatile Consumer<String> onCompleted = listener -> { };

	private static final ThreadLocal<UUID> lastFailureOnThisThread = new ThreadLocal<>();

	SqliteEventPublicationRepository(JdbcClient jdbc, EventSerializer serializer) {
		this.jdbc = jdbc;
		this.serializer = serializer;
	}

	/** Quem é avisado, com o id do listener, quando uma publicação conclui (o {@link EventRetry}). */
	void whenCompleted(Consumer<String> callback) {
		this.onCompleted = callback;
	}

	/** A publicação que falhou por último nesta thread (o Modulith marca a falha e a exceção sobe em seguida). */
	Optional<UUID> takeLastFailureOnThisThread() {
		UUID id = lastFailureOnThisThread.get();
		lastFailureOnThisThread.remove();
		return Optional.ofNullable(id);
	}

	@Override
	public TargetEventPublication create(TargetEventPublication publication) {
		Object event = publication.getEvent();
		jdbc.sql("""
				INSERT INTO event_publication (id, listener_id, event_type, serialized_event, publication_date, status)
				VALUES (:id, :listener, :type, :json, :at, :status)
				""")
			.param("id", publication.getIdentifier().toString())
			.param("listener", publication.getTargetIdentifier().getValue())
			.param("type", event.getClass().getName())
			.param("json", String.valueOf(serializer.serialize(event)))
			.param("at", text(publication.getPublicationDate()))
			.param("status", Status.PUBLISHED.name())
			.update();
		return publication;
	}

	@Override
	public void markProcessing(UUID identifier) {
		jdbc.sql("UPDATE event_publication SET status = :status WHERE id = :id AND completion_date IS NULL")
			.param("status", Status.PROCESSING.name())
			.param("id", identifier.toString())
			.update();
	}

	@Override
	public void markCompleted(UUID identifier, Instant completionDate) {
		List<String> listener = jdbc.sql("SELECT listener_id FROM event_publication WHERE id = :id")
			.param("id", identifier.toString())
			.query(String.class)
			.list();
		lastFailureOnThisThread.remove();
		int changed = jdbc.sql("""
				UPDATE event_publication SET completion_date = :at, status = :status, next_retry_at = NULL, last_error = NULL
				WHERE id = :id AND completion_date IS NULL
				""")
			.param("at", text(completionDate))
			.param("status", Status.COMPLETED.name())
			.param("id", identifier.toString())
			.update();
		if (changed > 0) {
			listener.forEach(onCompleted);
		}
	}

	@Override
	public void markCompleted(Object event, PublicationTargetIdentifier target, Instant completionDate) {
		jdbc.sql("""
				SELECT id FROM event_publication
				WHERE listener_id = :listener AND serialized_event = :json AND completion_date IS NULL
				ORDER BY publication_date
				""")
			.param("listener", target.getValue())
			.param("json", String.valueOf(serializer.serialize(event)))
			.query(String.class)
			.list()
			.stream()
			.findFirst()
			.ifPresent(id -> markCompleted(UUID.fromString(id), completionDate));
	}

	@Override
	public void markFailed(UUID identifier) {
		jdbc.sql("UPDATE event_publication SET status = :status WHERE id = :id AND completion_date IS NULL")
			.param("status", Status.FAILED.name())
			.param("id", identifier.toString())
			.update();
		lastFailureOnThisThread.set(identifier);
	}

	@Override
	public boolean markResubmitted(UUID identifier, Instant resubmissionDate) {
		return jdbc.sql("""
				UPDATE event_publication
				SET status = :status, last_resubmission_date = :at, completion_attempts = completion_attempts + 1,
				    next_retry_at = NULL
				WHERE id = :id AND completion_date IS NULL
				""")
			.param("status", Status.RESUBMITTED.name())
			.param("at", text(resubmissionDate))
			.param("id", identifier.toString())
			.update() > 0;
	}

	@Override
	public List<TargetEventPublication> findIncompletePublications() {
		return query("SELECT " + COLUMNS + " FROM event_publication WHERE completion_date IS NULL ORDER BY publication_date");
	}

	@Override
	public List<TargetEventPublication> findIncompletePublicationsPublishedBefore(Instant instant) {
		return jdbc.sql("SELECT " + COLUMNS + " FROM event_publication WHERE completion_date IS NULL "
				+ "AND publication_date < :before ORDER BY publication_date")
			.param("before", text(instant))
			.query(this::publication)
			.list();
	}

	@Override
	public Optional<TargetEventPublication> findIncompletePublicationsByEventAndTargetIdentifier(Object event,
			PublicationTargetIdentifier target) {
		return jdbc.sql("SELECT " + COLUMNS + " FROM event_publication WHERE completion_date IS NULL "
				+ "AND listener_id = :listener AND serialized_event = :json ORDER BY publication_date")
			.param("listener", target.getValue())
			.param("json", String.valueOf(serializer.serialize(event)))
			.query(this::publication)
			.list()
			.stream()
			.findFirst();
	}

	@Override
	public List<TargetEventPublication> findCompletedPublications() {
		return query("SELECT " + COLUMNS + " FROM event_publication WHERE completion_date IS NOT NULL "
				+ "ORDER BY publication_date");
	}

	@Override
	public List<TargetEventPublication> findFailedPublications(FailedCriteria criteria) {
		return jdbc.sql("SELECT " + COLUMNS + " FROM event_publication WHERE status = :status "
				+ "AND publication_date < :before ORDER BY publication_date LIMIT :max")
			.param("status", Status.FAILED.name())
			.param("before", text(criteria.getPublicationDateReference()))
			.param("max", criteria.getMaxItemsToRead())
			.query(this::publication)
			.list();
	}

	@Override
	public List<TargetEventPublication> findByStatus(Status status) {
		return jdbc.sql("SELECT " + COLUMNS + " FROM event_publication WHERE status = :status ORDER BY publication_date")
			.param("status", status.name())
			.query(this::publication)
			.list();
	}

	@Override
	public int countByStatus(Status status) {
		return jdbc.sql("SELECT COUNT(*) FROM event_publication WHERE status = :status")
			.param("status", status.name())
			.query(Integer.class)
			.single();
	}

	@Override
	public void deletePublications(List<UUID> identifiers) {
		identifiers.forEach(id -> jdbc.sql("DELETE FROM event_publication WHERE id = :id").param("id", id.toString()).update());
	}

	@Override
	public void deleteCompletedPublications() {
		jdbc.sql("DELETE FROM event_publication WHERE completion_date IS NOT NULL").update();
	}

	@Override
	public void deleteCompletedPublicationsBefore(Instant instant) {
		jdbc.sql("DELETE FROM event_publication WHERE completion_date IS NOT NULL AND completion_date < :before")
			.param("before", text(instant))
			.update();
	}

	// ---- o que o EventRetry precisa

	/** Esperando a fonte: incompleta, com reenvio marcado e a última falha de fonte fora (a seção "Em segundo plano"). */
	private static final String WAITING_FOR_SOURCE = " WHERE completion_date IS NULL AND next_retry_at IS NOT NULL "
			+ "AND source_failures > 0 AND last_failure = 'SOURCE'";

	/** O estado de reenvio de uma publicação. */
	record RetryState(UUID id, String listenerId, Status status, int sourceFailures, int itemFailures,
			Instant nextRetryAt, Instant publicationDate) {
	}

	Optional<RetryState> retryState(UUID id) {
		return jdbc.sql(retrySelect() + " WHERE id = :id").param("id", id.toString()).query(this::retry).list().stream().findFirst();
	}

	/** As publicações incompletas, com o estado de reenvio. */
	List<RetryState> incomplete() {
		return jdbc.sql(retrySelect() + " WHERE completion_date IS NULL ORDER BY publication_date")
			.query(this::retry)
			.list();
	}

	/**
	 * Na subida, o que uma execução anterior largou incompleto sem estar {@code FAILED} (o Cofre caiu antes de tratar,
	 * no meio ou antes de o reenvio terminar) passa a {@code FAILED}, o único estado que o
	 * {@code FailedEventPublications} reenvia. Largada é a publicada antes de {@code runStartedAt}: a publicada depois é
	 * desta execução, e o listener dela ainda pode estar rodando (#618). Não mexe nas contagens nem na hora marcada.
	 */
	void markStaleFailed(Instant runStartedAt) {
		jdbc.sql("UPDATE event_publication SET status = :failed WHERE completion_date IS NULL AND status <> :failed "
				+ "AND publication_date < :before")
			.param("failed", Status.FAILED.name())
			.param("before", text(runStartedAt))
			.update();
	}

	/** As publicações à espera de reenvio com a hora marcada até {@code now}. */
	List<RetryState> due(Instant now) {
		return jdbc.sql(retrySelect() + " WHERE completion_date IS NULL AND next_retry_at IS NOT NULL "
				+ "AND next_retry_at <= :now ORDER BY next_retry_at")
			.param("now", text(now))
			.query(this::retry)
			.list();
	}

	/** As publicações do listener que esperam o reenvio porque a fonte estava fora. */
	List<RetryState> waitingForSource(String listenerId) {
		return jdbc.sql(retrySelect() + WAITING_FOR_SOURCE + " AND listener_id = :listener")
			.param("listener", listenerId)
			.query(this::retry)
			.list();
	}

	/** As que esperam a fonte voltar, de todos os listeners (o "tentar de novo", #550). */
	List<RetryState> waitingForSource() {
		return jdbc.sql(retrySelect() + WAITING_FOR_SOURCE).query(this::retry).list();
	}

	/** A hora marcada mais cedo, se alguma publicação espera. */
	Optional<Instant> earliestRetry() {
		return jdbc.sql("SELECT MIN(next_retry_at) FROM event_publication WHERE completion_date IS NULL "
				+ "AND next_retry_at IS NOT NULL")
			.query(String.class)
			.list()
			.stream()
			.filter(text -> text != null)
			.findFirst()
			.map(Instant::parse);
	}

	void recordFailure(UUID id, String error, boolean source, int sourceFailures, int itemFailures, Instant nextRetryAt) {
		jdbc.sql("""
				UPDATE event_publication
				SET status = :status, last_error = :error, last_failure = :kind, source_failures = :source,
				    item_failures = :item, next_retry_at = :next
				WHERE id = :id AND completion_date IS NULL
				""")
			.param("status", Status.FAILED.name())
			.param("kind", source ? "SOURCE" : "ITEM")
			.param("error", error)
			.param("source", sourceFailures)
			.param("item", itemFailures)
			.param("next", nextRetryAt == null ? null : text(nextRetryAt))
			.param("id", id.toString())
			.update();
	}

	/** As publicações que falharam e ainda não concluíram, para a tela "Em segundo plano". */
	record FailedRow(UUID id, String listenerId, Object event, String error, boolean source, int sourceFailures,
			int itemFailures, Instant nextRetryAt) {
	}

	List<FailedRow> failed() {
		return failed("", Map.of());
	}

	/** As que falharam, de um listener (pelo pedaço do {@code listener_id}, o nome da classe). */
	List<FailedRow> failedOf(String listener) {
		return failed(" AND listener_id LIKE :listener", Map.of("listener", "%" + listener + "%"));
	}

	private List<FailedRow> failed(String filter, Map<String, ?> params) {
		return jdbc.sql("SELECT id, listener_id, event_type, serialized_event, last_error, last_failure, source_failures, "
				+ "item_failures, next_retry_at FROM event_publication WHERE completion_date IS NULL "
				+ "AND (source_failures > 0 OR item_failures > 0)" + filter + " ORDER BY publication_date")
			.params(params)
			.query((rs, row) -> {
			String next = rs.getString("next_retry_at");
			return new FailedRow(UUID.fromString(rs.getString("id")), rs.getString("listener_id"),
					event(rs.getString("event_type"), rs.getString("serialized_event")),
					String.valueOf(rs.getString("last_error")), "SOURCE".equals(rs.getString("last_failure")),
					rs.getInt("source_failures"), rs.getInt("item_failures"), next == null ? null : Instant.parse(next));
		}).list();
	}

	/** O evento; se não desserializa (classe renomeada, dado antigo), o nome do tipo: a linha continua na lista. */
	private Object event(String type, String json) {
		try {
			return serializer.deserialize(json, Class.forName(type));
		}
		catch (ClassNotFoundException | RuntimeException e) {
			return type;
		}
	}

	/**
	 * Zera as contagens de falha: as publicações recomeçam do zero e ficam com o reenvio vencido em {@code dueAt}, para
	 * que nenhuma fique sem hora se o reenvio que vem em seguida não sair (o banco ocupado, #618). Em poucas instruções
	 * (uma por pedaço) em vez de uma por publicação: com o banco ocupado, ou todas as de um pedaço recomeçam ou nenhuma.
	 */
	void resetFailures(Collection<UUID> ids, Instant dueAt) {
		List<String> all = ids.stream().map(UUID::toString).toList();
		for (int from = 0; from < all.size(); from += 500) {
			jdbc.sql("UPDATE event_publication SET source_failures = 0, item_failures = 0, next_retry_at = :due, "
					+ "last_failure = NULL WHERE id IN (:ids) AND completion_date IS NULL")
				.param("due", text(dueAt))
				.param("ids", all.subList(from, Math.min(from + 500, all.size())))
				.update();
		}
	}

	/** Tira a hora marcada de todas, em poucas instruções em vez de uma por publicação (#604). */
	void clearRetry(Collection<UUID> ids) {
		List<String> all = ids.stream().map(UUID::toString).toList();
		// em pedaços: o SQLite limita os parâmetros de uma instrução
		for (int from = 0; from < all.size(); from += 500) {
			jdbc.sql("UPDATE event_publication SET next_retry_at = NULL WHERE id IN (:ids)")
				.param("ids", all.subList(from, Math.min(from + 500, all.size())))
				.update();
		}
	}

	void scheduleRetry(UUID id, Instant at) {
		jdbc.sql("UPDATE event_publication SET next_retry_at = :next WHERE id = :id AND completion_date IS NULL")
			.param("next", text(at))
			.param("id", id.toString())
			.update();
	}

	private String retrySelect() {
		return "SELECT id, listener_id, status, source_failures, item_failures, next_retry_at, publication_date "
				+ "FROM event_publication";
	}

	private RetryState retry(ResultSet rs, int row) throws SQLException {
		String next = rs.getString("next_retry_at");
		return new RetryState(UUID.fromString(rs.getString("id")), rs.getString("listener_id"),
				Status.valueOf(rs.getString("status")), rs.getInt("source_failures"), rs.getInt("item_failures"),
				next == null ? null : Instant.parse(next), Instant.parse(rs.getString("publication_date")));
	}

	private List<TargetEventPublication> query(String sql) {
		return jdbc.sql(sql).query(this::publication).list();
	}

	private TargetEventPublication publication(ResultSet rs, int row) throws SQLException {
		String completed = rs.getString("completion_date");
		String resubmitted = rs.getString("last_resubmission_date");
		Class<?> type;
		try {
			type = Class.forName(rs.getString("event_type"));
		}
		catch (ClassNotFoundException e) {
			throw new IllegalStateException("Tipo de evento desconhecido: " + rs.getString("event_type"), e);
		}
		return new StoredPublication(UUID.fromString(rs.getString("id")),
				serializer.deserialize(rs.getString("serialized_event"), type),
				PublicationTargetIdentifier.of(rs.getString("listener_id")), Instant.parse(rs.getString("publication_date")),
				Optional.ofNullable(completed).map(Instant::parse), Status.valueOf(rs.getString("status")),
				rs.getInt("completion_attempts"), resubmitted == null ? null : Instant.parse(resubmitted));
	}

	private static String text(Instant instant) {
		return INSTANT.format(instant);
	}
}
