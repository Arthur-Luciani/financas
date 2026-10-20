package dev.financas.history.infra;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.simple.JdbcClient;

import dev.financas.boot.support.TestDatabase;
import dev.financas.history.application.ChangeHistory.BatchSummary;
import dev.financas.history.application.TrackedAggregate;
import dev.financas.history.application.TrackedAggregates;
import dev.financas.history.domain.AggregateChange;
import dev.financas.history.domain.AggregateKey;
import dev.financas.history.domain.ChangeBatch;
import dev.financas.history.domain.ChangeCause;
import dev.financas.history.domain.OpenBatch;

class JdbcChangeHistoryTest {

	private static final Instant AT = Instant.parse("2026-10-09T12:00:00Z");

	private static final AggregateKey NOTE_1 = new AggregateKey("note", 1);

	private static final AggregateKey NOTE_2 = new AggregateKey("note", 2);

	@TempDir
	Path dir;

	private JdbcClient jdbc;

	private JdbcChangeHistory history;

	@BeforeEach
	void setUp() {
		jdbc = TestDatabase.copyIn(dir);
		history = new JdbcChangeHistory(jdbc, new TrackedAggregates(List.of(new Notes())));
	}

	@Test
	void pagesWalkTheWholeHistoryAndNewBatchesDoNotShiftThem() {
		List<Long> ids = new java.util.ArrayList<>();
		for (int i = 0; i < 5; i++) {
			ids.add(history.save(AT.plusSeconds(i), OpenBatch.of(ChangeCause.TRANSACTION).describe("Lote " + i).record(NOTE_1, "a", "b")));
		}
		long anchor = ids.getLast();

		history.save(AT.plusSeconds(10), OpenBatch.of(ChangeCause.TRANSACTION).describe("Depois").record(NOTE_1, "b", "c"));

		assertThat(history.count(null)).isEqualTo(6);
		assertThat(history.count(anchor)).isEqualTo(5);
		assertThat(history.page(0, 2, anchor)).extracting(BatchSummary::id).containsExactly(ids.get(4), ids.get(3));
		assertThat(history.page(2, 2, anchor)).extracting(BatchSummary::id).containsExactly(ids.get(2), ids.get(1));
		assertThat(history.page(4, 2, anchor)).extracting(BatchSummary::id).containsExactly(ids.get(0));
		assertThat(history.page(0, 2, null)).hasSize(2).first().extracting(BatchSummary::summary).isEqualTo("Depois");
	}

	@Test
	void aBatchGoesAndComesBackWithItsSnapshots() {
		OpenBatch open = OpenBatch.of(ChangeCause.TRANSACTION)
			.describe("Classificar: Mercado")
			.record(NOTE_1, "pendente", "Mercado")
			.record(NOTE_2, null, "nova");

		long id = history.save(AT, open);

		ChangeBatch batch = history.find(id).orElseThrow();
		assertThat(batch.at()).isEqualTo(AT);
		assertThat(batch.cause()).isEqualTo(ChangeCause.TRANSACTION);
		assertThat(batch.summary()).isEqualTo("Classificar: Mercado");
		assertThat(batch.undoes()).isNull();
		assertThat(batch.undoneBy()).isNull();
		assertThat(batch.changes()).containsExactly(new AggregateChange(NOTE_1, "pendente", "Mercado"),
				new AggregateChange(NOTE_2, null, "nova"));
	}

	@Test
	void anUndoBatchPointsToTheUndoneOne() {
		long first = history.save(AT, OpenBatch.of(ChangeCause.TRANSACTION).record(NOTE_1, "a", "b"));
		long undo = history.save(AT.plusSeconds(1),
				OpenBatch.of(ChangeCause.UNDO).undoing(first).record(NOTE_1, "b", "a"));

		assertThat(history.find(first).orElseThrow().undoneBy()).isEqualTo(undo);
		assertThat(history.find(undo).orElseThrow().undoes()).isEqualTo(first);
		assertThat(history.recent(10)).extracting(BatchSummary::id).containsExactly(undo, first);
		assertThat(history.recent(10).getLast().undoable()).isFalse();
		assertThat(history.recent(10).getFirst().undoable()).isTrue();
	}

	@Test
	void theTimelineAndTheLaterBatchesAreByAggregate() {
		long first = history.save(AT, OpenBatch.of(ChangeCause.TRANSACTION).record(NOTE_1, "a", "b"));
		long other = history.save(AT, OpenBatch.of(ChangeCause.TRANSACTION).record(NOTE_2, "x", "y"));
		long second = history.save(AT, OpenBatch.of(ChangeCause.TRANSACTION).record(NOTE_1, "b", "c"));

		assertThat(history.touching(NOTE_1)).extracting(BatchSummary::id).containsExactly(second, first);
		assertThat(history.laterTouching(first, List.of(NOTE_1))).extracting(BatchSummary::id)
			.containsExactly(second);
		assertThat(history.laterTouching(first, List.of(NOTE_1, NOTE_2))).extracting(BatchSummary::id)
			.containsExactly(second, other);
		assertThat(history.recent(10)).first().extracting(BatchSummary::changeCount).isEqualTo(1);
	}

	@Test
	void theDatabaseRefusesChangingOrDeletingTheHistory() {
		history.save(AT, OpenBatch.of(ChangeCause.TRANSACTION).record(NOTE_1, "a", "b"));

		for (String sql : List.of("UPDATE change_batch SET summary = 'x'", "DELETE FROM change_batch",
				"UPDATE aggregate_change SET after = 'x'", "DELETE FROM aggregate_change")) {
			assertThatThrownBy(() -> jdbc.sql(sql).update()).as(sql)
				.isInstanceOf(DataAccessException.class)
				.hasMessageContaining("O histórico é só de inclusão");
		}
	}

	@Test
	void anUnknownBatchIsEmpty() {
		assertThat(history.find(99)).isEmpty();
	}

	/** Um tipo de agregado mínimo: o estado é um texto e a fotografia é o próprio texto. */
	private static final class Notes implements TrackedAggregate<String> {

		@Override
		public String type() {
			return "note";
		}

		@Override
		public Optional<String> find(long id) {
			return Optional.empty();
		}

		@Override
		public void restore(List<String> states, List<Long> removedIds) {
		}

		@Override
		public String toSnapshot(String state) {
			return state;
		}

		@Override
		public String fromSnapshot(String snapshot) {
			return snapshot;
		}
	}
}
