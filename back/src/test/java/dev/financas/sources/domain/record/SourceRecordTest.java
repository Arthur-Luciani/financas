package dev.financas.sources.domain.record;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;

import org.junit.jupiter.api.Test;

class SourceRecordTest {

	private static final Instant AGORA = Instant.parse("2026-08-05T12:00:00Z");

	private static final String PAYLOAD = "{\"id\":\"t1\",\"amount\":-87.4}";

	@Test
	void aReceivedRecordKeepsThePayloadAsItCameWithItsDigest() {
		SourceRecord registro = SourceRecord.received(1L, RecordKind.TRANSACTION, "t1", "p1", PAYLOAD, AGORA);

		assertThat(registro.id()).isNull();
		assertThat(registro.entryId()).isNull();
		assertThat(registro.payload()).isEqualTo(PAYLOAD);
		assertThat(registro.digest()).hasSize(64).matches("[0-9a-f]+");
	}

	@Test
	void theDigestTellsTheVersion() {
		SourceRecord primeiro = SourceRecord.received(1L, RecordKind.TRANSACTION, "t1", null, PAYLOAD, AGORA);
		SourceRecord depois = SourceRecord.received(1L, RecordKind.TRANSACTION, "t1", null, PAYLOAD,
				AGORA.plusSeconds(3600));
		SourceRecord mudou = SourceRecord.received(1L, RecordKind.TRANSACTION, "t1", null,
				"{\"id\":\"t1\",\"amount\":-88}", AGORA);

		assertThat(depois.digest()).isEqualTo(primeiro.digest());
		assertThat(mudou.digest()).isNotEqualTo(primeiro.digest());
	}

	@Test
	void aRecordIsLinkedToTheFactItGenerated() {
		SourceRecord registro = SourceRecord.received(1L, RecordKind.TRANSACTION, "t1", null, PAYLOAD, AGORA)
			.linkedTo(42L);

		assertThat(registro.entryId()).isEqualTo(42L);
	}

	@Test
	void anAccountRecordIsNotLinkedToAFact() {
		SourceRecord conta = SourceRecord.received(1L, RecordKind.ACCOUNT, "c1", null, "{}", AGORA);

		assertThatThrownBy(() -> conta.linkedTo(42L)).isInstanceOf(IllegalStateException.class);
	}

	@Test
	void thePayloadIsRequired() {
		assertThatThrownBy(() -> SourceRecord.received(1L, RecordKind.TRANSACTION, "t1", null, " ", AGORA))
			.isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	void withIdKeepsTheRest() {
		SourceRecord registro = SourceRecord.received(1L, RecordKind.TRANSACTION, "t1", "p1", PAYLOAD, AGORA)
			.linkedTo(42L)
			.withId(5L);

		assertThat(registro.id()).isEqualTo(5L);
		assertThat(registro.entryId()).isEqualTo(42L);
		assertThat(registro.externalId()).isEqualTo("t1");
		assertThat(registro.payload()).isEqualTo(PAYLOAD);
	}
}
