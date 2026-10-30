package dev.financas.classification.web.correction;

import org.jspecify.annotations.Nullable;

/**
 * A mudança de uma revisada como a API recebe (ADR-0033, item 5); o controller recusa a falta da categoria.
 *
 * @param accountId a categoria nova
 */
record ReviewEditRequest(@Nullable Long accountId) {
}
