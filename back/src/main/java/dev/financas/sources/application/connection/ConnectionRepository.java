package dev.financas.sources.application.connection;

import java.util.List;
import java.util.NoSuchElementException;
import java.util.Optional;

import dev.financas.sources.domain.connection.Connection;
import dev.financas.sources.domain.connection.SourceKind;

/** Port das conexões, com o mapa de contas. */
public interface ConnectionRepository {

	/** Uma página das conexões, por id (#558, etapa 6: nenhuma lista sem limite). */
	List<Connection> findPage(int offset, int limit);

	/** Um lote de quem passa por todas: as de id maior que {@code afterId}, por id, até {@code limit}. */
	List<Connection> findBatch(long afterId, int limit);

	Optional<Connection> findById(long id);

	/**
	 * Busca a conexão, que precisa existir.
	 *
	 * @throws NoSuchElementException se não existe
	 */
	default Connection findExisting(long id) {
		return findById(id).orElseThrow(() -> new NoSuchElementException("A conexão " + id + " não existe"));
	}

	Optional<Connection> findByExternalId(SourceKind source, String externalId);

	/** Grava a conexão e o mapa (sem id, cria). Um vínculo do mapa nunca muda depois de gravado. */
	Connection save(Connection connection);
}
