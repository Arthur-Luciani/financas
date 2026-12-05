package dev.financas.classification.application.suggestion;

import java.util.Collection;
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

	/** As destas assinaturas que foram dispensadas. */
	Set<String> find(Kind kind, Collection<String> signatures);

	/** As dispensadas que começam por um destes prefixos. */
	Set<String> findStartingWith(Kind kind, Collection<String> prefixes);

	/** Dispensa a sugestão (idempotente). */
	void add(Kind kind, String signature);
}
