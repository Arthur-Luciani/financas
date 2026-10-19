package dev.financas.boot.infra.health;

import java.lang.management.ManagementFactory;
import java.lang.management.MemoryMXBean;
import java.util.Optional;

import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.MigrationInfo;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.info.BuildProperties;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.stereotype.Component;

import dev.financas.boot.application.health.SystemStatus;
import dev.financas.boot.infra.config.CofreDataProperties;

/**
 * Versão pelo {@code META-INF/build-info.properties} (goal {@code build-info} do Maven) e banco
 * pelo histórico do Flyway. Fora de um build do Maven (direto da IDE), a versão é "dev". A memória
 * é a que a JVM usa no heap e fora dele (metaspace, código compilado), sem contar a reservada.
 */
@Component
class SpringSystemStatus implements SystemStatus {

	private final ObjectProvider<BuildProperties> build;

	private final Flyway flyway;

	private final CofreDataProperties data;

	private final Environment environment;

	SpringSystemStatus(ObjectProvider<BuildProperties> build, Flyway flyway, CofreDataProperties data,
			Environment environment) {
		this.build = build;
		this.flyway = flyway;
		this.data = data;
		this.environment = environment;
	}

	@Override
	public String dataDir() {
		return data.resolveDbPath().getParent().toString();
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

	@Override
	public boolean demo() {
		return environment.acceptsProfiles(Profiles.of("demo"));
	}

	@Override
	public long memoryMb() {
		MemoryMXBean memory = ManagementFactory.getMemoryMXBean();
		long bytes = memory.getHeapMemoryUsage().getUsed() + memory.getNonHeapMemoryUsage().getUsed();
		return Math.round(bytes / (1024.0 * 1024.0));
	}
}
