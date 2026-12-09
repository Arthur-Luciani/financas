package dev.financas.history.infra;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.file.Path;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.simple.JdbcClient;

import dev.financas.boot.support.TestDatabase;
import dev.financas.history.application.ChangeHistory.ChangeSetSummary;
import dev.financas.history.application.TrackedAggregate;
import dev.financas.history.application.TrackedAggregates;
import dev.financas.history.domain.AggregateChange;
import dev.financas.history.domain.AggregateKey;
import dev.financas.history.domain.ChangeSet;
import dev.financas.history.domain.ChangeCause;
import dev.financas.history.domain.OpenChangeSet;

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
	void pagesWalkTheWholeHistoryAndNewChangeSetsDoNotShiftThem() {
		List<Long> ids = new java.util.ArrayList<>();
		for (int i = 0; i < 5; i++) {
			ids.add(history.save(AT.plusSeconds(i), OpenChangeSet.of(ChangeCause.TRANSACTION).describe("Alteração " + i).record(NOTE_1, "a", "b")));
		}
		long anchor = ids.getLast();

		history.save(AT.plusSeconds(10), OpenChangeSet.of(ChangeCause.TRANSACTION).describe("Depois").record(NOTE_1, "b", "c"));

		assertThat(history.count(null)).isEqualTo(6);
		assertThat(history.count(anchor)).isEqualTo(5);
		assertThat(history.newest(anchor)).isEqualTo(anchor);
		assertThat(history.newest(null)).isGreaterThan(anchor);
		assertThat(history.newest(0L)).isNull();
		assertThat(history.page(0, 2, anchor)).extracting(ChangeSetSummary::id).containsExactly(ids.get(4), ids.get(3));
		assertThat(history.page(2, 2, anchor)).extracting(ChangeSetSummary::id).containsExactly(ids.get(2), ids.get(1));
		assertThat(history.page(4, 2, anchor)).extracting(ChangeSetSummary::id).containsExactly(ids.get(0));
		assertThat(history.page(0, 2, null)).hasSize(2).first().extracting(ChangeSetSummary::summary).isEqualTo("Depois");
	}

	@Test
	void aChangeSetGoesAndComesBackWithItsSnapshots() {
		OpenChangeSet open = OpenChangeSet.of(ChangeCause.TRANSACTION)
			.describe("Classificar: Mercado")
			.record(NOTE_1, "pendente", "Mercado")
			.record(NOTE_2, null, "nova");

		long id = history.save(AT, open);

		ChangeSet changeSet = history.find(id).orElseThrow();
		assertThat(changeSet.at()).isEqualTo(AT);
		assertThat(changeSet.cause()).isEqualTo(ChangeCause.TRANSACTION);
		assertThat(changeSet.summary()).isEqualTo("Classificar: Mercado");
		assertThat(changeSet.undoes()).isNull();
		assertThat(changeSet.undoneBy()).isNull();
		assertThat(changeSet.changes()).containsExactly(new AggregateChange(NOTE_1, "pendente", "Mercado"),
				new AggregateChange(NOTE_2, null, "nova"));
	}

	@Test
	void anUndoChangeSetPointsToTheUndoneOne() {
		long first = history.save(AT, OpenChangeSet.of(ChangeCause.TRANSACTION).record(NOTE_1, "a", "b"));
		long undo = history.save(AT.plusSeconds(1),
				OpenChangeSet.of(ChangeCause.UNDO).undoing(first).record(NOTE_1, "b", "a"));

		assertThat(history.find(first).orElseThrow().undoneBy()).isEqualTo(undo);
		assertThat(history.find(undo).orElseThrow().undoes()).isEqualTo(first);
		assertThat(history.recent(10)).extracting(ChangeSetSummary::id).containsExactly(undo, first);
		assertThat(history.recent(10).getLast().undoable()).isFalse();
		assertThat(history.recent(10).getFirst().undoable()).isTrue();
	}

	@Test
	void theTimelineAndTheLaterChangeSetsAreByAggregate() {
		long first = history.save(AT, OpenChangeSet.of(ChangeCause.TRANSACTION).record(NOTE_1, "a", "b"));
		long other = history.save(AT, OpenChangeSet.of(ChangeCause.TRANSACTION).record(NOTE_2, "x", "y"));
		long second = history.save(AT, OpenChangeSet.of(ChangeCause.TRANSACTION).record(NOTE_1, "b", "c"));

		assertThat(history.touching(NOTE_1)).extracting(ChangeSetSummary::id).containsExactly(second, first);
		assertThat(history.laterTouching(first, List.of(NOTE_1))).extracting(ChangeSetSummary::id)
			.containsExactly(second);
		assertThat(history.laterTouching(first, List.of(NOTE_1, NOTE_2))).extracting(ChangeSetSummary::id)
			.containsExactly(second, other);
		assertThat(history.recent(10)).first().extracting(ChangeSetSummary::changeCount).isEqualTo(1);
	}

	@Test
	void theDatabaseRefusesChangingOrDeletingTheHistory() {
		history.save(AT, OpenChangeSet.of(ChangeCause.TRANSACTION).record(NOTE_1, "a", "b"));

		for (String sql : List.of("UPDATE change_set SET summary = 'x'", "DELETE FROM change_set",
				"UPDATE aggregate_change SET after = 'x'", "DELETE FROM aggregate_change")) {
			assertThatThrownBy(() -> jdbc.sql(sql).update()).as(sql)
				.isInstanceOf(DataAccessException.class)
				.hasMessageContaining("O histórico é só de inclusão");
		}
	}

	@Test
	void anUnknownChangeSetIsEmpty() {
		assertThat(history.find(99)).isEmpty();
	}

	/** Um tipo de agregado mínimo: o estado é um texto e a fotografia é o próprio texto. */
	private static final class Notes implements TrackedAggregate<String> {

		@Override
		public String type() {
			return "note";
		}

		@Override
		public Map<Long, String> findByIds(Collection<Long> ids) {
			return Map.of();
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
