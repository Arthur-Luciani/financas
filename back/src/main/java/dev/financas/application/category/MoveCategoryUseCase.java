package dev.financas.application.category;

import java.util.List;
import java.util.Objects;

import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import dev.financas.domain.category.Category;

/**
 * Caso de uso: subir/descer uma categoria entre as irmas ativas (no topo, isso muda os
 * atalhos de teclado da revisao). Troca de posicao com a vizinha; nos extremos nao faz
 * nada.
 */
@Component
public class MoveCategoryUseCase {

	public enum Direction {
		UP, DOWN
	}

	private final CategoryRepository categoryRepository;

	public MoveCategoryUseCase(CategoryRepository categoryRepository) {
		this.categoryRepository = categoryRepository;
	}

	@Transactional
	public void execute(long id, Direction direction) {
		Category category = categoryRepository.findExisting(id);
		List<Category> siblings = categoryRepository.findAll()
			.stream()
			.filter(c -> Objects.equals(c.parentId(), category.parentId()) && !c.archived())
			.toList();
		int index = -1;
		for (int i = 0; i < siblings.size(); i++) {
			if (siblings.get(i).id().equals(category.id())) {
				index = i;
			}
		}
		int neighbor = direction == Direction.UP ? index - 1 : index + 1;
		if (index < 0 || neighbor < 0 || neighbor >= siblings.size()) {
			return;
		}
		Category other = siblings.get(neighbor);
		categoryRepository.save(category.withPosition(other.position()));
		categoryRepository.save(other.withPosition(category.position()));
	}
}
