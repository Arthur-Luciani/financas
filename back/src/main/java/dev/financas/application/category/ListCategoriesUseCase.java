package dev.financas.application.category;

import java.util.List;

import org.springframework.stereotype.Component;

import dev.financas.domain.category.Category;

/** Caso de uso: listar as categorias, na ordem da tela. */
@Component
public class ListCategoriesUseCase {

	private final CategoryRepository categoryRepository;

	public ListCategoriesUseCase(CategoryRepository categoryRepository) {
		this.categoryRepository = categoryRepository;
	}

	public List<Category> execute() {
		return categoryRepository.findAll();
	}
}
