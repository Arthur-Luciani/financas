package dev.financas.classification.infra.order;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;

import dev.financas.classification.application.order.SearchOrderUseCase;
import dev.financas.ledger.domain.transaction.ExpenseRecorded;

/**
 * O listener fino da busca do pedido (ADR-0045): depois do commit da transação que passou a ser gasto, na thread do
 * trabalho ({@code eventos-pedidos}), chama o caso de uso. Desligado por {@code cofre.email.enabled=false} (os testes).
 * Sem {@code @Transactional}: a busca na rede não segura a transação de escrita do SQLite.
 */
@Component
@ConditionalOnProperty(name = "cofre.email.enabled", havingValue = "true", matchIfMissing = true)
public class SearchOrderOnExpenseRecorded {

	private final SearchOrderUseCase search;

	public SearchOrderOnExpenseRecorded(SearchOrderUseCase search) {
		this.search = search;
	}

	@TransactionalEventListener
	@Async("eventos-pedidos")
	void on(ExpenseRecorded event) {
		if (event.transactionId() != null) {
			search.execute(event.transactionId(), false);
		}
	}
}
