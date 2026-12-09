package dev.financas.sources.infra.record;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeFormatterBuilder;
import java.util.List;
import java.util.Optional;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import dev.financas.sources.application.record.SourceRecordRepository;
import dev.financas.sources.domain.record.RecordKind;
import dev.financas.sources.domain.record.SourceRecord;

/**
 * Os registros de origem com {@link JdbcClient}. Só de inclusão (o banco recusa {@code UPDATE} e
 * {@code DELETE}, V5); a mesma versão (conexão, tipo, id externo e digest) não entra duas vezes.
 */
@Repository
public class JdbcSourceRecordRepository implements SourceRecordRepository {

	private static final DateTimeFormatter INSTANT = new DateTimeFormatterBuilder().appendInstant(9).toFormatter();

	private final JdbcClient jdbc;

	public JdbcSourceRecordRepository(JdbcClient jdbc) {
		this.jdbc = jdbc;
	}

	@Override
	public SourceRecord save(SourceRecord record) {
		insert(record);
		return jdbc.sql("""
				SELECT * FROM source_record
				WHERE connection_id = :connection AND kind = :kind AND external_id = :external AND digest = :digest""")
			.param("connection", record.connectionId())
			.param("kind", record.kind().name())
			.param("external", record.externalId())
			.param("digest", record.digest())
			.query(JdbcSourceRecordRepository::record)
			.single();
	}

	@Override
	public void saveAll(List<SourceRecord> records) {
		records.forEach(this::insert);
	}

	private void insert(SourceRecord record) {
		jdbc.sql("""
				INSERT INTO source_record (connection_id, kind, external_id, provider_id, payload, digest, received_at,
				    entry_id)
				VALUES (:connection, :kind, :external, :provider, :payload, :digest, :received, :entry)
				ON CONFLICT (connection_id, kind, external_id, digest) DO NOTHING""")
			.param("connection", record.connectionId())
			.param("kind", record.kind().name())
			.param("external", record.externalId())
			.param("provider", record.providerId())
			.param("payload", record.payload())
			.param("digest", record.digest())
			.param("received", INSTANT.format(record.receivedAt()))
			.param("entry", record.entryId())
			.update();
	}

	@Override
	public Optional<LocalDate> oldestOpenPending(long connectionId, long accountId) {
		// o lançamento é do Livro: o registro só diz que ele veio da conexão
		return jdbc.sql("""
				SELECT min(e.posted_on) FROM source_record r JOIN entry e ON e.id = r.entry_id
				WHERE r.connection_id = :connection AND e.account_id = :account AND e.role = 'FACT'
				    AND e.status = 'PENDING'""")
			.param("connection", connectionId)
			.param("account", accountId)
			.query((rs, i) -> Optional.ofNullable(rs.getString(1)).map(LocalDate::parse))
			.single();
	}

	@Override
	public List<SourceRecord> findLinked(long connectionId) {
		return jdbc.sql("SELECT * FROM source_record WHERE connection_id = :connection AND entry_id IS NOT NULL ORDER BY id")
			.param("connection", connectionId)
			.query(JdbcSourceRecordRepository::record)
			.list();
	}

	@Override
	public List<SourceRecord> findByEntryId(long entryId) {
		return jdbc.sql("SELECT * FROM source_record WHERE entry_id = :entry ORDER BY id")
			.param("entry", entryId)
			.query(JdbcSourceRecordRepository::record)
			.list();
	}

	private static SourceRecord record(ResultSet rs, int row) throws SQLException {
		return new SourceRecord(rs.getLong("id"), rs.getLong("connection_id"), RecordKind.valueOf(rs.getString("kind")),
				rs.getString("external_id"), rs.getString("provider_id"), rs.getString("payload"), rs.getString("digest"),
				Instant.parse(rs.getString("received_at")), rs.getObject("entry_id") == null ? null : rs.getLong("entry_id"));
	}
}
