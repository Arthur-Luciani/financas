package dev.financas.sources.infra.pluggy;

import java.time.Clock;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Monta a fonte Pluggy: configuração, cliente HTTP, tradutor e o {@code SourceGateway}. */
@Configuration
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
