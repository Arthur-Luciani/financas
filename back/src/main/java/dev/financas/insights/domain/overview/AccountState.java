package dev.financas.insights.domain.overview;

import dev.financas.ledger.domain.account.Account;
import dev.financas.ledger.domain.balance.BalanceCheck;

/**
 * O que o "A fazer" olha de uma conta acompanhada.
 *
 * @param lastAnchor a âncora mais recente, conferida; nula se não há
 * @param hasEntries a conta tem lançamento
 */
public record AccountState(Account account, BalanceCheck lastAnchor, boolean hasEntries) {
}
