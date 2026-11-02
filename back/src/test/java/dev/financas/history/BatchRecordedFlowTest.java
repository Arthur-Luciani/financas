package dev.financas.history;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import dev.financas.boot.support.FlowTest;
import dev.financas.history.application.BatchRecorded;
import dev.financas.history.application.ChangeRecorder;
import dev.financas.history.application.TrackedAggregate;
import dev.financas.history.domain.AggregateChange;
import dev.financas.history.domain.AggregateKey;
import dev.financas.history.domain.ChangeCause;

/**
 * O aviso de lote gravado (ADR-0043): vem depois do commit, uma vez por lote de fora, e nunca no rollback. Com o banco
 * de verdade e os lotes abertos pelo {@link ChangeRecorder}, dentro e fora de uma transação.
 */
@Import(BatchRecordedFlowTest.NoticeConfig.class)
class BatchRecordedFlowTest extends FlowTest {

	private static final AggregateKey NOTE = new AggregateKey("note", 1);

	record Notice(ChangeCause cause, List<AggregateChange> changes) {
	}

	static final class Notices implements BatchRecorded {

		final List<Notice> all = new ArrayList<>();

		@Override
		public void recorded(ChangeCause cause, List<AggregateChange> changes) {
			all.add(new Notice(cause, changes));
		}
	}

	/** Um tipo de agregado mínimo: o estado é um texto e a fotografia é o próprio texto. */
	static final class Notes implements TrackedAggregate<String> {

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

	@TestConfiguration
	static class NoticeConfig {

		@Bean
		Notices notices() {
			return new Notices();
		}

		@Bean
		Notes notes() {
			return new Notes();
		}
	}

	@Autowired
	ChangeRecorder recorder;

	@Autowired
	Notices notices;

	@Autowired
	PlatformTransactionManager transactions;

	@BeforeEach
	void clean() {
		notices.all.clear();
	}

	@Test
	void noticeComesAfterTheCommitOnceForTheOutermostBatch() {
		new TransactionTemplate(transactions).executeWithoutResult(status -> {
			recorder.within(ChangeCause.TRANSACTION, () -> {
				recorder.within(ChangeCause.TRANSACTION, () -> recorder.changed(NOTE, "a", "b"));
				recorder.changed(new AggregateKey("note", 2), null, "c");
			});
			assertThat(notices.all).as("dentro da transação ainda não avisa").isEmpty();
		});

		assertThat(notices.all).singleElement().satisfies(notice -> {
			assertThat(notice.cause()).isEqualTo(ChangeCause.TRANSACTION);
			assertThat(notice.changes()).extracting(change -> change.key().id()).containsExactly(1L, 2L);
		});
	}

	@Test
	void noTransactionNoticesRightAfterSaving() {
		recorder.within(ChangeCause.PAYEES, () -> recorder.changed(NOTE, "a", "b"));

		assertThat(notices.all).singleElement().satisfies(notice -> assertThat(notice.cause()).isEqualTo(ChangeCause.PAYEES));
	}

	@Test
	void rolledBackBatchDoesNotNotice() {
		assertThatThrownBy(() -> new TransactionTemplate(transactions).executeWithoutResult(status -> {
			recorder.within(ChangeCause.TRANSACTION, () -> recorder.changed(NOTE, "a", "b"));
			throw new IllegalStateException("falhou depois do lote");
		})).isInstanceOf(IllegalStateException.class);

		assertThat(notices.all).isEmpty();
	}

	@Test
	void emptyBatchDoesNotNotice() {
		recorder.within(ChangeCause.TRANSACTION, () -> {
		});

		assertThat(notices.all).isEmpty();
	}
}
