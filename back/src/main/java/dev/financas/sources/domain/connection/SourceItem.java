package dev.financas.sources.domain.connection;

import java.time.Instant;
import java.util.Objects;

/**
 * A conexão como a fonte a vê agora (no Pluggy, o item), traduzida.
 *
 * @param detail    o que o usuário precisa saber, se a fonte disse algo; nulo se nada
 * @param updatedAt quando a fonte terminou de atualizar os dados pela última vez; nulo se nunca
 */
public record SourceItem(ConnectionStatus status, String detail, Instant updatedAt) {

	public SourceItem {
		Objects.requireNonNull(status, "status must not be null");
		if (status == ConnectionStatus.NEW) {
			throw new IllegalArgumentException("A fonte não informa uma conexão nova");
		}
	}
}
