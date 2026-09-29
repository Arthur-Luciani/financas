package dev.financas.application.category;

import java.util.List;
import java.util.NoSuchElementException;
import java.util.Optional;

import dev.financas.domain.category.Category;

/** Port de persistencia de {@link Category}, implementado por {@code infra.category}. */
public interface CategoryRepository {

	Category save(Category category);

	/** Todas, inclusive arquivadas: topo primeiro, cada nivel na ordem de {@code position}. */
	List<Category> findAll();

	Optional<Category> findById(long id);

	Optional<Category> findByCode(String code);

	/**
	 * Categoria que pode receber transacoes agora (existe e nao esta arquivada).
	 *
	 * @throws IllegalArgumentException se nao existir ou estiver arquivada
	 */
	default Category findActive(long id) {
		Category category = findById(id)
			.orElseThrow(() -> new IllegalArgumentException("Categoria " + id + " não existe"));
		if (category.archived()) {
			throw new IllegalArgumentException("A categoria " + category.name() + " está arquivada");
		}
		return category;
	}

	default Category findExisting(long id) {
		return findById(id).orElseThrow(() -> new NoSuchElementException("Categoria " + id + " não existe"));
	}
}
