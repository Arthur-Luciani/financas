package dev.financas.boot.domain.migration;

import java.util.List;

/**
 * Um favorecido do app antigo (v0).
 *
 * @param defaultCategoryId a categoria padrão; nula se não há
 * @param names             os nomes que o app antigo guardava, já normalizados
 */
public record V0Payee(long id, String nickname, Long defaultCategoryId, boolean self, List<String> names) {

	public V0Payee {
		names = List.copyOf(names);
	}

	/** Como o favorecido aparece no relatório: o apelido, senão o primeiro nome. */
	public String label() {
		return "Favorecido " + (nickname != null ? nickname : names.isEmpty() ? "#" + id : names.getFirst());
	}
}
