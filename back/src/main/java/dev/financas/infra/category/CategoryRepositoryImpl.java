package dev.financas.infra.category;

import java.util.List;
import java.util.Optional;

import org.springframework.stereotype.Repository;

import dev.financas.application.category.CategoryRepository;
import dev.financas.domain.category.Category;

/** Implementacao do port {@link CategoryRepository} via Spring Data JDBC. */
@Repository
class CategoryRepositoryImpl implements CategoryRepository {

	private final SpringDataCategoryRepository jdbcRepository;

	CategoryRepositoryImpl(SpringDataCategoryRepository jdbcRepository) {
		this.jdbcRepository = jdbcRepository;
	}

	@Override
	public Category save(Category category) {
		return jdbcRepository.save(CategoryEntity.from(category)).toDomain();
	}

	@Override
	public List<Category> findAll() {
		return jdbcRepository.findAllOrdered().stream().map(CategoryEntity::toDomain).toList();
	}

	@Override
	public Optional<Category> findById(long id) {
		return jdbcRepository.findById(id).map(CategoryEntity::toDomain);
	}

	@Override
	public Optional<Category> findByCode(String code) {
		return jdbcRepository.findByCode(code).map(CategoryEntity::toDomain);
	}
}
