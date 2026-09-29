package dev.financas.presentation.web.category;

import java.net.URI;
import java.util.List;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import dev.financas.application.category.CreateCategoryUseCase;
import dev.financas.application.category.ListCategoriesUseCase;
import dev.financas.application.category.MoveCategoryUseCase;
import dev.financas.application.category.UpdateCategoryUseCase;
import dev.financas.domain.category.Category;

/** Adapter HTTP de categorias: listar (inclusive arquivadas), criar, renomear, arquivar e reordenar. */
@RestController
@RequestMapping("/api/categories")
public class CategoryController {

	private final ListCategoriesUseCase listCategoriesUseCase;
	private final CreateCategoryUseCase createCategoryUseCase;
	private final UpdateCategoryUseCase updateCategoryUseCase;
	private final MoveCategoryUseCase moveCategoryUseCase;

	public CategoryController(ListCategoriesUseCase listCategoriesUseCase,
			CreateCategoryUseCase createCategoryUseCase, UpdateCategoryUseCase updateCategoryUseCase,
			MoveCategoryUseCase moveCategoryUseCase) {
		this.listCategoriesUseCase = listCategoriesUseCase;
		this.createCategoryUseCase = createCategoryUseCase;
		this.updateCategoryUseCase = updateCategoryUseCase;
		this.moveCategoryUseCase = moveCategoryUseCase;
	}

	/** Todas, inclusive arquivadas (o front filtra): topo primeiro, na ordem de cada nivel. */
	@GetMapping
	public List<CategoryResponse> list() {
		return listCategoriesUseCase.execute().stream().map(CategoryResponse::from).toList();
	}

	/** {@code {"name": "Futebol", "parentId": 5}}; sem {@code parentId}, categoria de topo. */
	@PostMapping
	public ResponseEntity<CategoryResponse> create(@RequestBody CreateRequest request) {
		Category created = createCategoryUseCase.execute(request.name(), request.parentId());
		return ResponseEntity.created(URI.create("/api/categories/" + created.id()))
			.body(CategoryResponse.from(created));
	}

	/** Campos nulos nao mudam: {@code {"name": "..."}} renomeia, {@code {"archived": true}} arquiva. */
	@PatchMapping("/{id}")
	public CategoryResponse update(@PathVariable long id, @RequestBody UpdateRequest request) {
		return CategoryResponse.from(updateCategoryUseCase.execute(id, request.name(), request.archived()));
	}

	/** {@code {"direction": "UP" | "DOWN"}} */
	@PostMapping("/{id}/move")
	public ResponseEntity<Void> move(@PathVariable long id, @RequestBody MoveRequest request) {
		moveCategoryUseCase.execute(id, request.direction());
		return ResponseEntity.noContent().build();
	}

	public record CreateRequest(String name, Long parentId) {
	}

	public record UpdateRequest(String name, Boolean archived) {
	}

	public record MoveRequest(MoveCategoryUseCase.Direction direction) {
	}

	public record CategoryResponse(long id, Long parentId, String name, int position, boolean countsAsSpending,
			String code, boolean archived) {

		public static CategoryResponse from(Category category) {
			return new CategoryResponse(category.id(), category.parentId(), category.name(), category.position(),
					category.countsAsSpending(), category.code(), category.archived());
		}
	}
}
