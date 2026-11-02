package dev.financas.classification.infra.order;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayDeque;
import java.util.Queue;
import java.util.concurrent.Executor;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.Test;

import dev.financas.classification.application.order.SearchOrdersUseCase.Round;

/** O trabalhador da busca de pedidos, sem relógio nem espera: o executor é uma fila que o teste roda. */
class OrderSearchWorkerTest {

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

	@Test
	void twoWakesWithARoundQueuedMakeOneRound() {
		OrderSearchWorker worker = new OrderSearchWorker(executor, () -> {
			rounds.incrementAndGet();
			return new Round(0, 0, null, false);
		});

		worker.wake();
		worker.wake();
		executor.runAll();

		assertThat(rounds).hasValue(1);
	}

	@Test
	void aRoundThatStoppedAtTheCeilingSchedulesAnotherAndAFailedOneDoesNot() {
		OrderSearchWorker more = new OrderSearchWorker(executor, () -> {
			return new Round(50, 1, null, rounds.incrementAndGet() < 3);
		});
		more.wake();
		executor.runAll();
		assertThat(rounds).hasValue(3);

		AtomicInteger failed = new AtomicInteger();
		OrderSearchWorker stopped = new OrderSearchWorker(executor, () -> {
			failed.incrementAndGet();
			return new Round(2, 0, "a caixa não respondeu", false);
		});
		stopped.wake();
		executor.runAll();
		assertThat(failed).hasValue(1);
	}

	@Test
	void aRoundThatThrowsDoesNotKillTheWorker() {
		OrderSearchWorker worker = new OrderSearchWorker(executor, () -> {
			if (rounds.incrementAndGet() == 1) {
				throw new IllegalStateException("boom");
			}
			return new Round(0, 0, null, false);
		});

		worker.wake();
		executor.runAll();
		worker.wake();
		executor.runAll();

		assertThat(rounds).hasValue(2);
	}
}
