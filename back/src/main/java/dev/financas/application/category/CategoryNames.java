package dev.financas.application.category;

import java.util.Locale;

import dev.financas.domain.category.Category;

/** Unicidade de nome entre todas as categorias (inclusive arquivadas), sem diferenciar caixa. */
final class CategoryNames {

	private CategoryNames() {
	}

	/**
	 * @param ignoreId categoria que pode ter o nome (a propria, ao renomear); nulo ao criar
	 * @throws IllegalStateException se ja existe outra categoria com esse nome
	 */
	static void ensureAvailable(CategoryRepository repository, String name, Long ignoreId) {
		String wanted = name.strip().replaceAll("\\s+", " ").toLowerCase(Locale.ROOT);
		for (Category c : repository.findAll()) {
			if (!c.id().equals(ignoreId) && c.name().toLowerCase(Locale.ROOT).equals(wanted)) {
				throw new IllegalStateException("Já existe uma categoria chamada \"" + c.name() + "\""
						+ (c.archived() ? " (arquivada)" : ""));
			}
		}
	}
}
