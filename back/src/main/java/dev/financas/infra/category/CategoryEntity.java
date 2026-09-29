package dev.financas.infra.category;

import org.springframework.data.annotation.Id;
import org.springframework.data.relational.core.mapping.Table;

import dev.financas.domain.category.Category;

/** Registro de persistencia de {@link Category} (tabela {@code category}). */
@Table("category")
record CategoryEntity(@Id Long id, Long parentId, String name, int position, boolean countsAsSpending, String code,
		boolean archived) {

	static CategoryEntity from(Category category) {
		return new CategoryEntity(category.id(), category.parentId(), category.name(), category.position(),
				category.countsAsSpending(), category.code(), category.archived());
	}

	Category toDomain() {
		return new Category(id, parentId, name, position, countsAsSpending, code, archived);
	}
}
