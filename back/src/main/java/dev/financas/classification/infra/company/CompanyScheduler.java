package dev.financas.classification.infra.company;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;

import dev.financas.classification.application.company.ConsultCompaniesUseCase;

/**
 * A consulta de CNPJ em segundo plano (ADR-0041, item 2): uma rodada logo depois da subida
 * ({@code cofre.cnpj.initial-delay}, 1 min) e a cada {@code cofre.cnpj.interval} (1 h). Desligada por
 * {@code cofre.cnpj.enabled=false} (os testes). Uma linha de log por rodada.
 */
@Configuration
@EnableScheduling
@ConditionalOnProperty(name = "cofre.cnpj.enabled", havingValue = "true", matchIfMissing = true)
public class CompanyScheduler {

	private static final Logger log = LoggerFactory.getLogger(CompanyScheduler.class);

	private final ConsultCompaniesUseCase consult;

	public CompanyScheduler(ConsultCompaniesUseCase consult) {
		this.consult = consult;
	}

	@Scheduled(initialDelayString = "${cofre.cnpj.initial-delay:PT1M}",
			fixedDelayString = "${cofre.cnpj.interval:PT1H}")
	void run() {
		try {
			ConsultCompaniesUseCase.Round round = consult.round();
			if (round.stoppedBy() != null) {
				log.info("Consulta de CNPJ: {} consultados; parou porque {}", round.consulted(), round.stoppedBy());
			}
			else if (round.consulted() > 0) {
				log.info("Consulta de CNPJ: {} consultados", round.consulted());
			}
		}
		catch (RuntimeException e) {
			log.warn("A consulta de CNPJ falhou: {}", e.getMessage());
		}
	}
}
