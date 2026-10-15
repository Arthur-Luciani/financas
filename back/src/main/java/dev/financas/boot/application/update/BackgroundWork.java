package dev.financas.boot.application.update;

import java.time.Duration;

/** Port: o trabalho em segundo plano que uma atualização não deve cortar no meio (a sincronização). */
public interface BackgroundWork {

	/** Espera o que estiver em andamento terminar, por no máximo {@code max}. */
	void awaitIdle(Duration max);
}
