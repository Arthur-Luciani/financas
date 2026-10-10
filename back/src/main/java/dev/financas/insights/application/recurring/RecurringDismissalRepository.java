package dev.financas.insights.application.recurring;

import java.util.Set;

/**
 * Port dos grupos que o usuário disse que não são recorrentes (ADR-0007, item 6). É preferência da
 * tela, como as sugestões dispensadas: não passa pelo histórico.
 */
public interface RecurringDismissalRepository {

	Set<String> findAll();

	/** Idempotente. */
	void add(String groupKey);

	/** Idempotente. */
	void remove(String groupKey);
}
