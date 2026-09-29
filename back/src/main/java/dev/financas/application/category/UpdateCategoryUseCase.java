package dev.financas.application.category;

import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import dev.financas.domain.category.Category;

/**
 * Caso de uso: renomear e/ou arquivar/restaurar uma categoria (campos nulos nao mudam).
 *
 * Arquivar uma categoria de topo arquiva as subcategorias dela junto. Restaurar uma
 * subcategoria exige a mae ativa; restaurar a mae nao restaura as filhas (o usuario
 * escolhe quais voltar).
 */
@Component
public class UpdateCategoryUseCase {

	private final CategoryRepository categoryRepository;

	public UpdateCategoryUseCase(CategoryRepository categoryRepository) {
		this.categoryRepository = categoryRepository;
	}

	@Transactional
	public Category execute(long id, String name, Boolean archived) {
		Category category = categoryRepository.findExisting(id);

		if (name != null) {
			CategoryNames.ensureAvailable(categoryRepository, name, category.id());
			category = category.rename(name);
		}

		if (Boolean.TRUE.equals(archived) && !category.archived()) {
			category = category.archive();
			if (category.isTopLevel()) {
				for (Category child : categoryRepository.findAll()) {
					if (category.id().equals(child.parentId()) && !child.archived()) {
						categoryRepository.save(child.archive());
					}
				}
			}
		}
		else if (Boolean.FALSE.equals(archived) && category.archived()) {
			if (!category.isTopLevel() && categoryRepository.findExisting(category.parentId()).archived()) {
				throw new IllegalStateException("Restaure a categoria principal antes da subcategoria");
			}
			category = category.restore();
		}
		return categoryRepository.save(category);
	}
}
