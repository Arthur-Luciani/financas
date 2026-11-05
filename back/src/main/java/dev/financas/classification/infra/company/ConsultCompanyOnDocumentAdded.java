package dev.financas.classification.infra.company;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;

import dev.financas.classification.application.company.ConsultCompanyUseCase;
import dev.financas.classification.domain.payee.PayeeDocumentAdded;

/**
 * O listener fino da consulta de CNPJ (ADR-0045): depois do commit que deu o CNPJ ao favorecido, na thread do trabalho
 * ({@code eventos-cnpj}), chama o caso de uso. A pausa entre consultas é do {@code BrasilApiClient}. Desligado por
 * {@code cofre.cnpj.enabled=false} (os testes). Sem {@code @Transactional}: a consulta à rede não segura a transação
 * de escrita do SQLite, e a gravação da resposta é uma só.
 */
@Component
@ConditionalOnProperty(name = "cofre.cnpj.enabled", havingValue = "true", matchIfMissing = true)
public class ConsultCompanyOnDocumentAdded {

	private final ConsultCompanyUseCase consult;

	public ConsultCompanyOnDocumentAdded(ConsultCompanyUseCase consult) {
		this.consult = consult;
	}

	@TransactionalEventListener
	@Async("eventos-cnpj")
	void on(PayeeDocumentAdded event) {
		consult.execute(event.cnpj());
	}
}
