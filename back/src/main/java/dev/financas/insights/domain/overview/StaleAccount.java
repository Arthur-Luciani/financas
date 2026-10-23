package dev.financas.insights.domain.overview;

import java.time.LocalDate;

import org.jspecify.annotations.Nullable;

/**
 * Conta acompanhada sem dados novos.
 *
 * @param since o dia da última âncora; nulo se a conta nunca foi conferida
 */
public record StaleAccount(long accountId, String name, @Nullable LocalDate since) {
}
