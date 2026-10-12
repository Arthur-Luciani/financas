package dev.financas.boot.domain.migration;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import org.junit.jupiter.api.Test;

class CategoryOrderTest {

	@Test
	void parentsComeFirstByPositionThenEachParentsChildrenByPosition() {
		List<V0Category> categories = List.of(category(1, "Mercado", null, 1), category(3, "Transporte", null, 3),
				category(5, "Lazer", null, 2), category(12, "Combustível", 3L, 2), category(13, "Aplicativos", 3L, 1),
				category(14, "Cinema", 5L, 1));

		assertThat(CategoryOrder.of(categories)).extracting(V0Category::name)
			.containsExactly("Mercado", "Lazer", "Transporte", "Cinema", "Aplicativos", "Combustível");
	}

	@Test
	void notSpendingIsNotMigrated() {
		List<V0Category> categories = List.of(category(1, "Mercado", null, 1),
				new V0Category(11, "Não é gasto", null, 11, false, true));

		assertThat(CategoryOrder.of(categories)).extracting(V0Category::name).containsExactly("Mercado");
	}

	@Test
	void notSpendingIncludesItsSubcategoriesAndNoneIsMigrated() {
		List<V0Category> categories = List.of(new V0Category(11, "Não é gasto", null, 11, false, true),
				category(18, "Transferências", 11L, 1), category(1, "Mercado", null, 1));

		assertThat(CategoryOrder.notSpending(categories)).containsExactlyInAnyOrder(11L, 18L);
		assertThat(CategoryOrder.of(categories)).extracting(V0Category::name).containsExactly("Mercado");
	}

	@Test
	void theSamePositionIsOrderedById() {
		List<V0Category> categories = List.of(category(4, "B", null, 1), category(2, "A", null, 1));

		assertThat(CategoryOrder.of(categories)).extracting(V0Category::name).containsExactly("A", "B");
	}

	private static V0Category category(long id, String name, Long parentId, int position) {
		return new V0Category(id, name, parentId, position, false, false);
	}
}
