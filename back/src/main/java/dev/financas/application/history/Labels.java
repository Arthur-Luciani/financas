package dev.financas.application.history;

import dev.financas.application.category.CategoryRepository;
import dev.financas.domain.category.Category;
import dev.financas.domain.payee.Payee;

/** Textos curtos para os resumos dos lotes do historico, como a tela os mostra. */
public final class Labels {

	private Labels() {
	}

	/** "Hobbies › Futebol", "Mercado" ou "Sem categoria". */
	public static String category(CategoryRepository categories, Long id) {
		if (id == null) {
			return "Sem categoria";
		}
		Category category = categories.findById(id).orElse(null);
		if (category == null) {
			return "categoria " + id;
		}
		if (category.parentId() == null) {
			return category.name();
		}
		return categories.findById(category.parentId()).map(p -> p.name() + " › ").orElse("") + category.name();
	}

	/** O apelido ou o primeiro nome do extrato. */
	public static String payee(Payee payee) {
		return payee.nickname() != null ? payee.nickname() : payee.aliases().first();
	}
}
