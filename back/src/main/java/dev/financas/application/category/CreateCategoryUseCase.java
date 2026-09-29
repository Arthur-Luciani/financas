package dev.financas.application.category;

import java.util.Objects;

import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import dev.financas.domain.category.Category;

/**
 * Caso de uso: criar uma categoria de topo ou, com {@code parentId}, uma subcategoria.
 * Entra no fim da lista de irmaos.
 */
@Component
public class CreateCategoryUseCase {

	private final CategoryRepository categoryRepository;

	public CreateCategoryUseCase(CategoryRepository categoryRepository) {
		this.categoryRepository = categoryRepository;
	}

	@Transactional
	public Category execute(String name, Long parentId) {
		CategoryNames.ensureAvailable(categoryRepository, name, null);
		int position = categoryRepository.findAll()
			.stream()
			.filter(c -> Objects.equals(c.parentId(), parentId))
			.mapToInt(Category::position)
			.max()
			.orElse(0) + 1;
		Category category = parentId == null ? Category.createTopLevel(name, position)
				: Category.createSubcategory(categoryRepository.findExisting(parentId), name, position);
		return categoryRepository.save(category);
	}
}
