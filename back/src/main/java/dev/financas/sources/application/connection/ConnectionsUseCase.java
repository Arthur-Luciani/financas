package dev.financas.sources.application.connection;

import java.util.List;

import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import dev.financas.sources.application.sync.SourceGateway;
import dev.financas.sources.domain.connection.Connection;
import dev.financas.sources.domain.connection.SourceKind;

/**
 * Casos de uso das conexões: listar (com o estado e se há credencial) e criar a conexão com um item
 * do Pluggy. A conexão não é decisão sobre o dinheiro e não entra no histórico.
 */
@Component
public class ConnectionsUseCase {

	private final ConnectionRepository connections;

	private final SourceGateway gateway;

	public ConnectionsUseCase(ConnectionRepository connections, SourceGateway gateway) {
		this.connections = connections;
		this.gateway = gateway;
	}

	public List<Connection> list() {
		return connections.findAll();
	}

	/** A credencial da fonte está configurada? */
	public boolean credentialsConfigured() {
		return gateway.configured();
	}

	/** Onde o usuário põe a credencial: o mesmo arquivo que a sincronização cita quando ela falta. */
	public String credentialsLocation() {
		return gateway.credentialsLocation();
	}

	/** A conexão com o item; se já existe, a mesma (idempotente). */
	@Transactional
	public Connection create(String itemId) {
		Connection connection = Connection.pluggy(itemId);
		return connections.findByExternalId(SourceKind.PLUGGY, connection.externalId())
			.orElseGet(() -> connections.save(connection));
	}
}
