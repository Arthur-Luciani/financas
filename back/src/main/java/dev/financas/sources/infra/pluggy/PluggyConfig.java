package dev.financas.sources.infra.pluggy;

import java.time.Clock;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Monta a fonte Pluggy: configuração, cliente HTTP, tradutor e o {@code SourceGateway}. Desligada por
 * {@code cofre.pluggy.enabled=false} (o perfil {@code demo}, ADR-0024): sem estes beans, nada lê as
 * credenciais nem fala com o Pluggy.
 */
@Configuration
@ConditionalOnProperty(prefix = "cofre.pluggy", name = "enabled", havingValue = "true", matchIfMissing = true)
@EnableConfigurationProperties(PluggyProperties.class)
public class PluggyConfig {

	@Bean
	PluggySettings pluggySettings(PluggyProperties properties) {
		return new PluggySettings(properties);
	}

	@Bean
	PluggyGateway pluggyGateway(PluggyProperties properties, PluggySettings settings, Clock clock) {
		return new PluggyGateway(new PluggyClient(properties.baseUrl(), settings::credentials, clock),
				new PluggyTranslator(), settings);
	}
}
