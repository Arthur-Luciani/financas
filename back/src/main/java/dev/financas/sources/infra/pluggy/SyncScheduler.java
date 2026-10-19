package dev.financas.sources.infra.pluggy;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;

import dev.financas.sources.application.connection.ConnectionsUseCase;
import dev.financas.sources.application.sync.SyncConnectionUseCase;
import dev.financas.sources.application.sync.SyncResult;

/**
 * A sincronização sem webhook (o app roda local, sem URL pública): logo depois da subida e, com o
 * app ligado, uma verificação a cada {@code cofre.pluggy.sync.interval} (1 h). A verificação é leve:
 * lê o item e só busca as transações quando o Pluggy atualizou desde a última leitura (no Meu Pluggy,
 * uma vez por dia; o item não aceita atualização pedida).
 *
 * Na primeira vez, cria a conexão com o item do arquivo de credenciais, se ainda não existe.
 * Desligada por {@code cofre.pluggy.sync.enabled=false} (os testes) ou junto com a fonte, por
 * {@code cofre.pluggy.enabled=false} (o perfil {@code demo}).
 */
@Configuration
@EnableScheduling
@ConditionalOnProperty(name = { "cofre.pluggy.enabled", "cofre.pluggy.sync.enabled" }, havingValue = "true",
		matchIfMissing = true)
public class SyncScheduler {

	private static final Logger log = LoggerFactory.getLogger(SyncScheduler.class);

	private final SyncConnectionUseCase sync;

	private final ConnectionsUseCase connections;

	private final PluggySettings settings;

	public SyncScheduler(SyncConnectionUseCase sync, ConnectionsUseCase connections, PluggySettings settings) {
		this.sync = sync;
		this.connections = connections;
		this.settings = settings;
	}

	@Scheduled(initialDelayString = "${cofre.pluggy.sync.initial-delay:PT10S}",
			fixedDelayString = "${cofre.pluggy.sync.interval:PT1H}")
	void check() {
		try {
			if (!connections.credentialsConfigured()) {
				return;
			}
			settings.itemId().ifPresent(connections::create);
			for (SyncResult result : sync.syncAll(false)) {
				if (result.read()) {
					log.info("Sincronização da conexão {}: {} novas, {} revisadas, {} removidas",
							result.connection().id(), result.created(), result.revised(), result.removed());
				}
			}
		}
		catch (RuntimeException e) {
			log.warn("Verificação do Pluggy falhou: {}", e.getMessage());
		}
	}
}
