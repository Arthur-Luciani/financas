package dev.financas.classification.application.order;

import dev.financas.classification.domain.order.SearchWindow;

/**
 * A janela da busca de pedidos (port): o "desde" que vale agora. O {@code email.properties} é a fonte e a
 * {@link EmailSettingsStore} o grava; este repositório lê a janela e, em {@link #save}, publica os eventos dela
 * (ADR-0045), dentro da transação do caso de uso.
 */
public interface SearchWindowRepository {

	/** A janela que vale agora; sem "desde" se o email não está configurado. */
	SearchWindow current();

	/** Publica os eventos da janela, depois de a configuração ser gravada. */
	void save(SearchWindow window);
}
