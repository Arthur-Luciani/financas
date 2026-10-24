package dev.financas.classification.web.correction;

import org.jspecify.annotations.Nullable;

/**
 * A mudança de uma revisada como a API recebe (ADR-0033, item 5); o controller recusa a falta de um dos dois.
 *
 * @param accountId a categoria nova
 * @param remember  "Sempre para" o favorecido; {@code false} = só esta
 */
record ReviewEditRequest(@Nullable Long accountId, @Nullable Boolean remember) {
}
