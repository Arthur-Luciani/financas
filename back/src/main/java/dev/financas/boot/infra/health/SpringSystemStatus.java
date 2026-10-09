package dev.financas.boot.infra.health;

import java.util.Optional;

import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.MigrationInfo;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.info.BuildProperties;
import org.springframework.stereotype.Component;

import dev.financas.boot.application.health.SystemStatus;

/**
 * Versão pelo {@code META-INF/build-info.properties} (goal {@code build-info} do Maven) e banco
 * pelo histórico do Flyway. Fora de um build do Maven (direto da IDE), a versão é "dev".
 */
@Component
class SpringSystemStatus implements SystemStatus {

	private final ObjectProvider<BuildProperties> build;

	private final Flyway flyway;

	SpringSystemStatus(ObjectProvider<BuildProperties> build, Flyway flyway) {
		this.build = build;
		this.flyway = flyway;
	}

	@Override
	public String version() {
		BuildProperties properties = build.getIfAvailable();
		return properties == null ? "dev" : properties.getVersion();
	}

	@Override
	public Optional<String> schemaVersion() {
		MigrationInfo current = flyway.info().current();
		return Optional.ofNullable(current).map(info -> info.getVersion().getVersion());
	}
}
