package dev.financas.classification.application.suggestion;

import java.util.Set;

/**
 * Port das sugestões dispensadas: "não sugerir de novo" (regras) e "não é a mesma coisa"
 * (junções de transações e de favorecidos), pela assinatura. Preferência de tela, fora do histórico.
 */
public interface DismissalRepository {

	enum Kind {
		RULE, JOIN, MERGE
	}

	Set<String> findAll(Kind kind);

	/** Dispensa a sugestão (idempotente). */
	void add(Kind kind, String signature);
}
