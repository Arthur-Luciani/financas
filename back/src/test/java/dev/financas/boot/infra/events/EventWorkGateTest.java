package dev.financas.boot.infra.events;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.Test;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

/** A porta que segura o trabalho em segundo plano durante uma carga no banco (#604). */
class EventWorkGateTest {

	private static ThreadPoolTaskExecutor executor(EventWorkGate gate) {
		ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
		executor.setCorePoolSize(1);
		executor.setTaskDecorator(gate::guard);
		executor.initialize();
		return executor;
	}

	@Test
	void anOpenGateRunsTheWorkAtOnce() throws Exception {
		EventWorkGate gate = new EventWorkGate();
		ThreadPoolTaskExecutor executor = executor(gate);
		CountDownLatch ran = new CountDownLatch(1);

		executor.execute(ran::countDown);

		assertThat(ran.await(5, TimeUnit.SECONDS)).isTrue();
		executor.shutdown();
	}

	@Test
	void aClosedGateHoldsTheWorkWithoutBlockingWhoSubmittedItUntilItOpens() throws Exception {
		EventWorkGate gate = new EventWorkGate();
		ThreadPoolTaskExecutor executor = executor(gate);
		CountDownLatch ran = new CountDownLatch(1);

		gate.close();
		executor.execute(ran::countDown);

		assertThat(gate.isOpen()).isFalse();
		assertThat(ran.await(300, TimeUnit.MILLISECONDS)).isFalse();

		gate.open();

		assertThat(ran.await(5, TimeUnit.SECONDS)).isTrue();
		assertThat(gate.isOpen()).isTrue();
		executor.shutdown();
	}
}
