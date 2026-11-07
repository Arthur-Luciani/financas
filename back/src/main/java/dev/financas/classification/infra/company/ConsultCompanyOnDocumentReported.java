package dev.financas.classification.infra.company;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;

import dev.financas.classification.application.company.ConsultCompanyUseCase;
import dev.financas.ledger.domain.transaction.CounterpartyDocumentReported;

/**
 * O listener fino da consulta do CNPJ de quem chega (ADR-0045, ADR-0046): depois do commit que gravou o fato com CNPJ na
 * contraparte, na thread do trabalho ({@code eventos-cnpj}, a mesma fila do {@code ConsultCompanyOnDocumentAdded}),
 * chama o caso de uso. Desligado por {@code cofre.cnpj.enabled=false} (os testes).
 */
@Component
@ConditionalOnProperty(name = "cofre.cnpj.enabled", havingValue = "true", matchIfMissing = true)
public class ConsultCompanyOnDocumentReported {

	private final ConsultCompanyUseCase consult;

	public ConsultCompanyOnDocumentReported(ConsultCompanyUseCase consult) {
		this.consult = consult;
	}

	@TransactionalEventListener
	@Async("eventos-cnpj")
	void on(CounterpartyDocumentReported event) {
		// sem transação é a tarefa cnpj-ramo: completa o ramo da resposta guardada, em vez de consultar
		if (event.transactionId() == null) {
			consult.completeActivity(event.cnpj());
		}
		else {
			consult.execute(event.cnpj());
		}
	}
}
