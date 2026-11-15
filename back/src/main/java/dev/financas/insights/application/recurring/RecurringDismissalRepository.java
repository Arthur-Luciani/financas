package dev.financas.insights.application.recurring;

import java.util.Collection;
import java.util.Set;

/**
 * Port dos grupos que o usuário disse que não são recorrentes (ADR-0007, item 6). É preferência da
 * tela, como as sugestões dispensadas: não passa pelo histórico.
 */
public interface RecurringDismissalRepository {

	/** Dos grupos pedidos, os dispensados (#558, etapa 6: a pergunta, não a lista inteira). */
	Set<String> findAmong(Collection<String> groupKeys);

	/** Idempotente. */
	void add(String groupKey);

	/** Idempotente. */
	void remove(String groupKey);
}
