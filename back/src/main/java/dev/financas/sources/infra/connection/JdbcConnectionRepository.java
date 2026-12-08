package dev.financas.sources.infra.connection;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeFormatterBuilder;
import java.util.List;
import java.util.Optional;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.stereotype.Repository;

import dev.financas.sources.application.connection.ConnectionRepository;
import dev.financas.sources.domain.connection.AccountLink;
import dev.financas.sources.domain.connection.Connection;
import dev.financas.sources.domain.connection.ConnectionStatus;
import dev.financas.sources.domain.connection.SourceKind;
import dev.financas.sources.domain.snapshot.AccountKind;

/** As conexões e o mapa de contas com {@link JdbcClient}. Um vínculo do mapa só é incluído, nunca muda. */
@Repository
public class JdbcConnectionRepository implements ConnectionRepository {

	/** Largura fixa: a ordem do texto é a ordem do tempo. */
	private static final DateTimeFormatter INSTANT = new DateTimeFormatterBuilder().appendInstant(9).toFormatter();

	private final JdbcClient jdbc;

	public JdbcConnectionRepository(JdbcClient jdbc) {
		this.jdbc = jdbc;
	}

	@Override
	public List<Connection> findPage(int offset, int limit) {
		return jdbc.sql("SELECT * FROM source_connection ORDER BY id LIMIT :limit OFFSET :offset")
			.param("limit", limit)
			.param("offset", offset)
			.query(this::connection)
			.list();
	}

	@Override
	public List<Connection> findBatch(long afterId, int limit) {
		return jdbc.sql("SELECT * FROM source_connection WHERE id > :after ORDER BY id LIMIT :limit")
			.param("after", afterId)
			.param("limit", limit)
			.query(this::connection)
			.list();
	}

	@Override
	public Optional<Connection> findById(long id) {
		return jdbc.sql("SELECT * FROM source_connection WHERE id = :id")
			.param("id", id)
			.query(this::connection)
			.optional();
	}

	@Override
	public Optional<Connection> findByExternalId(SourceKind source, String externalId) {
		return jdbc.sql("SELECT * FROM source_connection WHERE source = :source AND external_id = :external")
			.param("source", source.name())
			.param("external", externalId)
			.query(this::connection)
			.optional();
	}

	/** Grava a conexão e inclui os vínculos novos; devolve a conexão com o id, sem reler. */
	@Override
	public Connection save(Connection connection) {
		long id;
		if (connection.id() == null) {
			KeyHolder key = new GeneratedKeyHolder();
			jdbc.sql("""
					INSERT INTO source_connection (source, external_id, status, status_detail, last_sync_at,
					    source_updated_at)
					VALUES (:source, :external, :status, :detail, :lastSync, :sourceUpdated)""")
				.param("source", connection.source().name())
				.param("external", connection.externalId())
				.param("status", connection.status().name())
				.param("detail", connection.statusDetail())
				.param("lastSync", format(connection.lastSyncAt()))
				.param("sourceUpdated", format(connection.sourceUpdatedAt()))
				.update(key);
			id = key.getKey().longValue();
		}
		else {
			id = connection.id();
			jdbc.sql("""
					UPDATE source_connection SET status = :status, status_detail = :detail, last_sync_at = :lastSync,
					    source_updated_at = :sourceUpdated
					WHERE id = :id""")
				.param("id", id)
				.param("status", connection.status().name())
				.param("detail", connection.statusDetail())
				.param("lastSync", format(connection.lastSyncAt()))
				.param("sourceUpdated", format(connection.sourceUpdatedAt()))
				.update();
		}
		for (AccountLink link : connection.accounts()) {
			jdbc.sql("""
					INSERT INTO source_account (connection_id, external_id, kind, name, account_id)
					VALUES (:connection, :external, :kind, :name, :account)
					ON CONFLICT (connection_id, external_id) DO NOTHING""")
				.param("connection", id)
				.param("external", link.externalId())
				.param("kind", link.kind().name())
				.param("name", link.name())
				.param("account", link.accountId())
				.update();
		}
		// o gravado é o que veio (os vínculos só são incluídos, na ordem): sem reler (#565, etapa 4)
		return connection.withId(id);
	}

	private Connection connection(ResultSet rs, int row) throws SQLException {
		long id = rs.getLong("id");
		List<AccountLink> links = jdbc
			.sql("SELECT external_id, kind, name, account_id FROM source_account WHERE connection_id = :id ORDER BY id")
			.param("id", id)
			.query((r, i) -> new AccountLink(r.getString("external_id"), AccountKind.valueOf(r.getString("kind")),
					r.getString("name"), r.getObject("account_id") == null ? null : r.getLong("account_id")))
			.list();
		return new Connection(id, SourceKind.valueOf(rs.getString("source")), rs.getString("external_id"),
				ConnectionStatus.valueOf(rs.getString("status")), rs.getString("status_detail"),
				parse(rs.getString("last_sync_at")), parse(rs.getString("source_updated_at")), links);
	}

	private static String format(Instant instant) {
		return instant == null ? null : INSTANT.format(instant);
	}

	private static Instant parse(String text) {
		return text == null ? null : Instant.parse(text);
	}
}
