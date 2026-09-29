package dev.financas.infra.category;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jdbc.repository.query.Query;
import org.springframework.data.repository.CrudRepository;

/** Repositorio tecnico Spring Data JDBC - detalhe de implementacao de {@code infra}. */
interface SpringDataCategoryRepository extends CrudRepository<CategoryEntity, Long> {

	/** Topo antes das subcategorias; cada nivel na ordem de {@code position}. */
	@Query("SELECT * FROM category ORDER BY parent_id IS NOT NULL, parent_id, position, id")
	List<CategoryEntity> findAllOrdered();

	@Query("SELECT * FROM category WHERE code = :code")
	Optional<CategoryEntity> findByCode(String code);
}
