package dev.financas.boot.infra.events;

import java.util.concurrent.CountDownLatch;

import org.springframework.stereotype.Component;

/**
 * A porta dos executores do trabalho em segundo plano (ADR-0045). Aberta, não muda nada. Fechada, o trabalho que chega
 * fica esperando na thread do executor (a de quem publicou não espera) até ela abrir.
 *
 * Quem faz uma carga grande no banco (a semeadura da demonstração) a fecha antes e a abre depois: o SQLite tem um
 * gravador só, e os listeners em segundo plano disputando o lock com a carga a deixavam sem o lock até o
 * {@code busy_timeout} acabar (#604).
 */
@Component
public class EventWorkGate {

	private volatile CountDownLatch closed = new CountDownLatch(0);

	/** Segura o trabalho em segundo plano que chegar daqui em diante. */
	public void close() {
		closed = new CountDownLatch(1);
	}

	/** Solta o que esperava. */
	public void open() {
		closed.countDown();
	}

	public boolean isOpen() {
		return closed.getCount() == 0;
	}

	/** Embrulha o trabalho para esperar a porta abrir antes de rodar. */
	Runnable guard(Runnable work) {
		return () -> {
			try {
				closed.await();
			}
			catch (InterruptedException e) {
				Thread.currentThread().interrupt();
				return;
			}
			work.run();
		};
	}
}
