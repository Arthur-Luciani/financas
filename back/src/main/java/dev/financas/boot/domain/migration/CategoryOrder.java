package dev.financas.boot.domain.migration;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * A ordem de criação das categorias antigas: as de topo pela posição, depois as filhas de cada uma
 * pela posição. Criadas nessa ordem, ficam na ordem de antes (a conta nova entra no fim das irmãs).
 * "Não é gasto" e as filhas dela não migram (ADR-0014, item 5).
 */
public final class CategoryOrder {

	private static final Comparator<V0Category> BY_POSITION = Comparator.comparingInt(V0Category::position)
		.thenComparingLong(V0Category::id);

	private CategoryOrder() {
	}

	public static List<V0Category> of(List<V0Category> categories) {
		Set<Long> notSpending = notSpending(categories);
		List<V0Category> migrated = categories.stream()
			.filter(category -> !notSpending.contains(category.id()))
			.toList();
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

	/** Os ids de "Não é gasto" e das filhas dela. */
	public static Set<Long> notSpending(List<V0Category> categories) {
		Set<Long> roots = categories.stream()
			.filter(V0Category::notSpending)
			.map(V0Category::id)
			.collect(Collectors.toSet());
		return categories.stream()
			.filter(category -> roots.contains(category.id()) || roots.contains(category.parentId()))
			.map(V0Category::id)
			.collect(Collectors.toUnmodifiableSet());
	}
}
