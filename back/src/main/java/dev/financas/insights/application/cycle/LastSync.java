package dev.financas.insights.application.cycle;

import java.time.Instant;
import java.util.Optional;

/**
 * Port: quando a fonte foi lida pela última vez (a última sincronização que leu, com ou sem novidade). As
 * Leituras não dependem das Fontes (ADR-0015, item 4): quem monta o app implementa.
 */
public interface LastSync {

	/** A última leitura de qualquer conexão; vazio se nunca houve. */
	Optional<Instant> at();
}
