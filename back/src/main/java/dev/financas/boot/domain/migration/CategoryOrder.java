package dev.financas.boot.domain.migration;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;

/**
 * A ordem de criação das categorias antigas: as de topo pela posição, depois as filhas de cada uma
 * pela posição. Criadas nessa ordem, ficam na ordem de antes (a conta nova entra no fim das irmãs).
 * "Não é gasto" não migra (ADR-0014, item 5).
 */
public final class CategoryOrder {

	private static final Comparator<V0Category> BY_POSITION = Comparator.comparingInt(V0Category::position)
		.thenComparingLong(V0Category::id);

	private CategoryOrder() {
	}

	public static List<V0Category> of(List<V0Category> categories) {
		List<V0Category> migrated = categories.stream().filter(category -> !category.notSpending()).toList();
		List<V0Category> parents = migrated.stream()
			.filter(category -> category.parentId() == null)
			.sorted(BY_POSITION)
			.toList();
		List<V0Category> ordered = new ArrayList<>(parents);
		for (V0Category parent : parents) {
			migrated.stream()
				.filter(category -> Objects.equals(category.parentId(), parent.id()))
				.sorted(BY_POSITION)
				.forEach(ordered::add);
		}
		return List.copyOf(ordered);
	}
}
