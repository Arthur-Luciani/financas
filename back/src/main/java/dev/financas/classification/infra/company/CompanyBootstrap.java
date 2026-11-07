package dev.financas.classification.infra.company;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/** Na subida, roda a tarefa única que publica a consulta do CNPJ pendente de antes dos eventos (ADR-0045, item 12). */
@Component
@ConditionalOnProperty(name = "cofre.cnpj.enabled", havingValue = "true", matchIfMissing = true)
public class CompanyBootstrap {

	private static final Logger log = LoggerFactory.getLogger(CompanyBootstrap.class);

	private final PendingCompaniesRepository pending;

	public CompanyBootstrap(PendingCompaniesRepository pending) {
		this.pending = pending;
	}

	@EventListener(ApplicationReadyEvent.class)
	void onReady() {
		try {
			int published = pending.publishOnce();
			if (published > 0) {
				log.info("Consulta de CNPJ: {} pendentes publicados", published);
			}
		}
		catch (RuntimeException e) {
			log.warn("A tarefa cnpj-pendentes falhou: {}", e.getMessage());
		}
		try {
			int published = pending.publishCounterpartiesOnce();
			if (published > 0) {
				log.info("Consulta de CNPJ: {} CNPJs de contrapartes publicados", published);
			}
		}
		catch (RuntimeException e) {
			log.warn("A tarefa cnpj-contrapartes falhou: {}", e.getMessage());
		}
		try {
			int published = pending.publishActivityOnce();
			if (published > 0) {
				log.info("Consulta de CNPJ: {} empresas sem o ramo publicadas", published);
			}
		}
		catch (RuntimeException e) {
			log.warn("A tarefa cnpj-ramo falhou: {}", e.getMessage());
		}
	}
}
