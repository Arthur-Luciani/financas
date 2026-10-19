package dev.financas.boot.infra.cycle;

import java.time.Instant;
import java.util.Objects;
import java.util.Optional;

import org.springframework.stereotype.Component;

import dev.financas.insights.application.cycle.LastSync;
import dev.financas.sources.application.connection.ConnectionRepository;
import dev.financas.sources.domain.connection.Connection;

/** A última sincronização do ciclo do Início: a leitura mais recente entre as conexões das Fontes. */
@Component
class ConnectionsLastSync implements LastSync {

	private final ConnectionRepository connections;

	ConnectionsLastSync(ConnectionRepository connections) {
		this.connections = connections;
	}

	@Override
	public Optional<Instant> at() {
		return connections.findAll()
			.stream()
			.map(Connection::lastSyncAt)
			.filter(Objects::nonNull)
			.max(Instant::compareTo);
	}
}
