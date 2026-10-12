package dev.financas.boot.domain.migration;

/**
 * Uma categoria do app antigo (v0), como está no {@code financas.db}.
 *
 * @param parentId    a mãe (dois níveis); nula no topo
 * @param position    a ordem entre as irmãs
 * @param notSpending a categoria "Não é gasto" ({@code NOT_SPENDING}), que não existe no Livro
 */
public record V0Category(long id, String name, Long parentId, int position, boolean archived, boolean notSpending) {
}
