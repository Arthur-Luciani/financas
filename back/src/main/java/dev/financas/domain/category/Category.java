package dev.financas.domain.category;

import java.util.Objects;

/**
 * Categoria de gasto (ou "Nao e gasto"), em dois niveis no maximo: categoria de topo
 * ({@code parentId == null}) e subcategoria (ex.: Lazer > Futebol). Uma transacao aponta
 * para uma so - a subcategoria ou a propria categoria de topo ("Lazer" geral) -, entao os
 * totais nunca duplicam.
 *
 * @param id               nulo enquanto nao persistida
 * @param position         ordem entre irmaos; no topo, define os atalhos da revisao
 * @param countsAsSpending {@code false} para o que nao e gasto; subcategoria herda da mae
 * @param code             identificador fixo das categorias usadas pelo proprio sistema
 *                         (ex.: {@link #NOT_SPENDING}); nulo nas demais
 * @param archived         some das opcoes, mas continua no historico
 */
public record Category(Long id, Long parentId, String name, int position, boolean countsAsSpending, String code,
		boolean archived) {

	/** Codigo da categoria "Nao e gasto", usada na categorizacao automatica. */
	public static final String NOT_SPENDING = "NOT_SPENDING";

	public static final int MAX_NAME_LENGTH = 40;

	public Category {
		name = validName(name);
	}

	/** Nova categoria de topo, que conta como gasto. */
	public static Category createTopLevel(String name, int position) {
		return new Category(null, null, name, position, true, null, false);
	}

	/** Nova subcategoria de {@code parent}; herda dela o "conta como gasto". */
	public static Category createSubcategory(Category parent, String name, int position) {
		if (!parent.isTopLevel()) {
			throw new IllegalArgumentException("Subcategoria só pode ficar dentro de uma categoria principal");
		}
		if (parent.archived()) {
			throw new IllegalStateException("A categoria " + parent.name() + " está arquivada");
		}
		return new Category(null, parent.id(), name, position, parent.countsAsSpending(), null, false);
	}

	public boolean isTopLevel() {
		return parentId == null;
	}

	/** Id da categoria de topo a que esta pertence (ela mesma, se for de topo). */
	public long topLevelId() {
		return isTopLevel() ? id : parentId;
	}

	public Category rename(String newName) {
		return new Category(id, parentId, newName, position, countsAsSpending, code, archived);
	}

	public Category withPosition(int newPosition) {
		return new Category(id, parentId, name, newPosition, countsAsSpending, code, archived);
	}

	public Category archive() {
		if (NOT_SPENDING.equals(code)) {
			throw new IllegalStateException("\"" + name + "\" é usada pelo sistema e não pode ser arquivada");
		}
		return new Category(id, parentId, name, position, countsAsSpending, code, true);
	}

	public Category restore() {
		return new Category(id, parentId, name, position, countsAsSpending, code, false);
	}

	private static String validName(String name) {
		Objects.requireNonNull(name, "name must not be null");
		String trimmed = name.strip().replaceAll("\\s+", " ");
		if (trimmed.isEmpty()) {
			throw new IllegalArgumentException("O nome da categoria não pode ficar vazio");
		}
		if (trimmed.length() > MAX_NAME_LENGTH) {
			throw new IllegalArgumentException("Nome de categoria com no máximo " + MAX_NAME_LENGTH + " caracteres");
		}
		return trimmed;
	}
}
