package dev.financas.sources.infra;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.simple.JdbcClient;

import dev.financas.boot.support.TestDatabase;
import dev.financas.sources.domain.connection.AccountLink;
import dev.financas.sources.domain.connection.Connection;
import dev.financas.sources.domain.connection.ConnectionStatus;
import dev.financas.sources.domain.connection.SourceItem;
import dev.financas.sources.domain.connection.SourceKind;
import dev.financas.sources.domain.record.RecordKind;
import dev.financas.sources.domain.record.SourceRecord;
import dev.financas.sources.domain.snapshot.AccountKind;
import dev.financas.sources.domain.snapshot.SourceAccount;
import dev.financas.sources.infra.connection.JdbcConnectionRepository;
import dev.financas.sources.infra.record.JdbcSourceRecordRepository;

/** Ida e volta da conexão (com o mapa) e dos registros de origem no SQLite, com as restrições da V5. */
class SourcesPersistenceTest {

	private static final Instant AGORA = Instant.parse("2026-10-10T15:00:00.123456789Z");

	@TempDir
	Path dir;

	private JdbcClient jdbc;

	private JdbcConnectionRepository connections;

	private JdbcSourceRecordRepository records;

	@BeforeEach
	void setUp() {
		jdbc = TestDatabase.copyIn(dir);
		connections = new JdbcConnectionRepository(jdbc);
		records = new JdbcSourceRecordRepository(jdbc);
	}

	@Test
	void aConnectionGoesAndComesBackWithItsMap() {
		jdbc.sql("INSERT INTO account (name, klass, type, position) VALUES ('Banco', 'ASSET', 'CHECKING', 9)").update();
		long checking = jdbc.sql("SELECT max(id) FROM account").query(Long.class).single();
		Connection connection = Connection.pluggy("item-1")
			.linked(new SourceAccount("c1", AccountKind.CHECKING, "Conta", null, "1", BigDecimal.ONE), checking)
			.linked(new SourceAccount("k1", AccountKind.CREDIT_CARD, "Cartão", null, "2", BigDecimal.ZERO), null)
			.synced(AGORA, new SourceItem(ConnectionStatus.LOGIN_ERROR, "Reconecte", AGORA.minusSeconds(60)));

		Connection saved = connections.save(connection);

		assertThat(saved.id()).isNotNull();
		assertThat(saved).isEqualTo(connection.withId(saved.id()));
		assertThat(connections.findByExternalId(SourceKind.PLUGGY, "item-1")).contains(saved);
		assertThat(connections.findPage(0, 10)).containsExactly(saved);
	}

	@Test
	void aLinkOfTheMapNeverChanges() {
		Connection saved = connections.save(Connection.pluggy("item-1")
			.linked(new SourceAccount("k1", AccountKind.CREDIT_CARD, "Cartão", null, "2", BigDecimal.ZERO), null));
		Connection tampered = new Connection(saved.id(), saved.source(), saved.externalId(), saved.status(), null,
				null, null, List.of(new AccountLink("k1", AccountKind.CREDIT_CARD, "Outro nome", null)));

		connections.save(tampered);

		// o save devolve o que recebeu, sem reler (#565, etapa 4); no banco o vínculo ficou como era
		assertThat(connections.findById(saved.id()).orElseThrow().accounts().getFirst().name()).isEqualTo("Cartão");
	}

	@Test
	void theSameVersionOfARecordIsKeptOnce() {
		long connection = connections.save(Connection.pluggy("item-1")).id();
		SourceRecord first = records
			.save(SourceRecord.received(connection, RecordKind.TRANSACTION, "t1", "p1", "{\"a\":1}", AGORA));
		SourceRecord again = records.save(
				SourceRecord.received(connection, RecordKind.TRANSACTION, "t1", "p1", "{\"a\":1}", AGORA.plusSeconds(9)));
		SourceRecord changed = records
			.save(SourceRecord.received(connection, RecordKind.TRANSACTION, "t1", "p1", "{\"a\":2}", AGORA));

		assertThat(again).isEqualTo(first);
		assertThat(changed.id()).isNotEqualTo(first.id());
		assertThat(first.receivedAt()).isEqualTo(AGORA);
		assertThat(first.providerId()).isEqualTo("p1");
	}

	@Test
	void recordsAreOnlyInserted() {
		long connection = connections.save(Connection.pluggy("item-1")).id();
		records.save(SourceRecord.received(connection, RecordKind.ACCOUNT, "c1", null, "{}", AGORA));

		assertThatThrownBy(() -> jdbc.sql("UPDATE source_record SET payload = '[]'").update())
			.isInstanceOf(DataAccessException.class)
			.hasMessageContaining("só de inclusão");
		assertThatThrownBy(() -> jdbc.sql("DELETE FROM source_record").update())
			.isInstanceOf(DataAccessException.class)
			.hasMessageContaining("só de inclusão");
	}

	@Test
	void anAccountRecordIsNotLinkedToAnEntry() {
		long connection = connections.save(Connection.pluggy("item-1")).id();

		assertThatThrownBy(() -> jdbc.sql("""
				INSERT INTO source_record (connection_id, kind, external_id, payload, digest, received_at, entry_id)
				VALUES (:c, 'ACCOUNT', 'c1', '{}', 'd', 'x', 1)""").param("c", connection).update())
			.isInstanceOf(DataAccessException.class);
	}
}
