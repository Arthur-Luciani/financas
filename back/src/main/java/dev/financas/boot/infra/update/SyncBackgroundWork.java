package dev.financas.boot.infra.update;

import java.time.Duration;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import dev.financas.boot.application.update.BackgroundWork;
import dev.financas.sources.application.sync.SyncConnectionUseCase;

/**
 * O que corre em segundo plano é a sincronização com a fonte. Se ela não terminar no prazo, a
 * atualização segue: o encerramento gracioso do serviço (I1) espera as requisições em andamento.
 */
@Component
class SyncBackgroundWork implements BackgroundWork {

	private static final Logger log = LoggerFactory.getLogger(SyncBackgroundWork.class);

	private final SyncConnectionUseCase sync;

	SyncBackgroundWork(SyncConnectionUseCase sync) {
		this.sync = sync;
	}

	@Override
	public void awaitIdle(Duration max) {
		if (!sync.awaitIdle(max)) {
			log.warn("A sincronização não terminou em {}: a atualização segue mesmo assim", max);
		}
	}
}
