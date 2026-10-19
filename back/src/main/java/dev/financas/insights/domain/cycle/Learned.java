package dev.financas.insights.domain.cycle;

import java.time.Instant;
import java.util.Objects;

/**
 * Uma coisa que o Cofre aprendeu (capítulo 4 da história, ADR-0027).
 *
 * @param id         a regra ({@code RULE_*}) ou o favorecido ({@code DEFAULT_CATEGORY}, {@code JOINED})
 * @param joinedName em {@code JOINED}, o nome do favorecido juntado neste; nulo nos outros
 */
public record Learned(Kind kind, Instant at, long id, String joinedName) {

	/** O que foi aprendido. */
	public enum Kind {
		/** Uma regra nova. */
		RULE_NEW,
		/** Uma regra que mudou o que diz. */
		RULE_EDITED,
		/** Um favorecido que ganhou (ou trocou) a categoria padrão. */
		DEFAULT_CATEGORY,
		/** Dois nomes do mesmo favorecido, juntados. */
		JOINED
	}

	public Learned {
		Objects.requireNonNull(kind, "kind must not be null");
		Objects.requireNonNull(at, "at must not be null");
	}
}
