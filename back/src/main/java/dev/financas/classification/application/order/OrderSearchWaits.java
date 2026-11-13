package dev.financas.classification.application.order;

import java.util.Optional;

/**
 * As buscas do pedido que falharam com a fonte fora e esperam o reenvio (port; ADR-0045). A infra lê o registro de
 * publicações: é por ele que o painel diz "esperando" em vez de "ainda não buscado", e a busca feita pela pessoa que
 * deu certo adianta as outras (#550).
 */
public interface OrderSearchWaits {

	/** O motivo da última falha, se a busca do pedido desta transação espera o Gmail ou o Ollama voltar. */
	Optional<String> waitingSource(long transactionId);

	/** O Gmail e o Ollama responderam (a busca feita pela pessoa deu certo): as buscas que esperavam vão na hora. */
	void sourceIsBack();
}
