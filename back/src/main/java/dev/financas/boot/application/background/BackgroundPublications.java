package dev.financas.boot.application.background;

import java.time.Instant;
import java.util.List;

import org.jspecify.annotations.Nullable;

/**
 * As publicações de evento que falharam (port; ADR-0045): o que a tela Sistema mostra em "Em segundo plano". A
 * infra implementa sobre o registro de publicações.
 */
public interface BackgroundPublications {

	/** As publicações que falharam e ainda não concluíram, das mais antigas para as mais novas. */
	List<Failure> failures();

	/**
	 * Reenvia na hora as publicações paradas, com as contagens zeradas, e as que esperam a fonte, com as contagens
	 * mantidas. Devolve quantas.
	 */
	int retryNow();

	/** Em que pé está uma publicação que falhou. */
	enum State {
		/** Erro do próprio item, no limite: só volta pelo "tentar de novo". */
		PARKED,
		/** A fonte estava fora: reenvio marcado, nunca para; o "tentar de novo" a adianta. */
		WAITING_SOURCE,
		/** Erro do próprio item, ainda com tentativas: reenvio marcado. */
		RETRYING
	}

	/**
	 * Uma publicação que falhou.
	 *
	 * @param work        o trabalho em português ("Consulta de CNPJ")
	 * @param subject     a que se refere (o CNPJ, ou a transação com data e valor)
	 * @param source      a fonte externa do trabalho ("BrasilAPI", "Gmail ou Ollama"), nulo se não usa
	 * @param attempts    quantas vezes falhou
	 * @param nextRetryAt quando será reenviada; nulo se parou
	 */
	record Failure(String id, String work, String subject, String error, State state, @Nullable String source,
			int attempts, @Nullable Instant nextRetryAt) {
	}
}
