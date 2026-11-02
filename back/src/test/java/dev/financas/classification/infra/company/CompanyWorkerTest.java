package dev.financas.classification.infra.company;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayDeque;
import java.util.List;
import java.util.Queue;
import java.util.concurrent.Executor;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.Test;

import dev.financas.classification.application.ClassificationAggregates;
import dev.financas.classification.application.company.ConsultCompaniesUseCase.Round;
import dev.financas.history.domain.AggregateChange;
import dev.financas.history.domain.AggregateKey;
import dev.financas.history.domain.ChangeCause;

/** O trabalhador do CNPJ (ADR-0043), sem relógio nem espera: o executor é uma fila que o teste roda. */
class CompanyWorkerTest {

	/** Guarda as tarefas; só roda quando o teste manda. */
	static final class ManualExecutor implements Executor {

		final Queue<Runnable> queue = new ArrayDeque<>();

		@Override
		public void execute(Runnable command) {
			queue.add(command);
		}

		void runAll() {
			while (!queue.isEmpty()) {
				queue.poll().run();
			}
		}
	}

	private final ManualExecutor executor = new ManualExecutor();

	private final AtomicInteger rounds = new AtomicInteger();

	private static final Round DONE = new Round(0, null, false);

	@Test
	void twoWakesWithARoundQueuedMakeOneRound() {
		CompanyWorker worker = new CompanyWorker(executor, () -> {
			rounds.incrementAndGet();
			return DONE;
		});

		worker.wake();
		worker.wake();
		executor.runAll();

		assertThat(rounds).hasValue(1);
	}

	@Test
	void aWakeDuringTheRoundMakesOneMoreAfterIt() {
		CompanyWorker[] holder = new CompanyWorker[1];
		holder[0] = new CompanyWorker(executor, () -> {
			if (rounds.incrementAndGet() == 1) {
				holder[0].wake();
				holder[0].wake();
			}
			return DONE;
		});

		holder[0].wake();
		executor.runAll();

		assertThat(rounds).hasValue(2);
	}

	@Test
	void moreSchedulesAnotherRoundUntilItEmpties() {
		CompanyWorker worker = new CompanyWorker(executor, () -> new Round(30, null, rounds.incrementAndGet() < 3));

		worker.wake();
		executor.runAll();

		assertThat(rounds).hasValue(3);
	}

	@Test
	void aFailedRoundDoesNotStopLaterOnes() {
		CompanyWorker worker = new CompanyWorker(executor, () -> {
			if (rounds.incrementAndGet() == 1) {
				throw new IllegalStateException("banco ocupado");
			}
			return DONE;
		});

		worker.wake();
		executor.runAll();
		worker.wake();
		executor.runAll();

		assertThat(rounds).hasValue(2);
	}

	@Test
	void onlyABatchThatChangedAPayeeWakesIt() {
		CompanyWorker worker = new CompanyWorker(executor, () -> {
			rounds.incrementAndGet();
			return DONE;
		});

		worker.onReady();
		executor.runAll();
		assertThat(rounds).hasValue(1);

		worker.recorded(ChangeCause.TRANSACTION,
				List.of(new AggregateChange(new AggregateKey("transaction", 1), "a", "b")));
		executor.runAll();
		assertThat(rounds).hasValue(1);

		worker.recorded(ChangeCause.SYNC, List.of(new AggregateChange(new AggregateKey("transaction", 1), "a", "b"),
				new AggregateChange(new AggregateKey(ClassificationAggregates.PAYEE, 7), null, "novo")));
		executor.runAll();
		assertThat(rounds).hasValue(2);
	}

	@Test
	void batchesBeforeTheStartupEndedDoNotWakeItAndTheStartupRoundCoversThem() {
		CompanyWorker worker = new CompanyWorker(executor, () -> {
			rounds.incrementAndGet();
			return DONE;
		});

		worker.recorded(ChangeCause.DEMO, List.of(new AggregateChange(new AggregateKey(ClassificationAggregates.PAYEE, 7), null, "novo")));
		executor.runAll();
		assertThat(rounds).hasValue(0);

		worker.onReady();
		executor.runAll();
		assertThat(rounds).hasValue(1);
	}
}
