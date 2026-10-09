package dev.financas.ledger.domain.account;

/**
 * Detalhes de uma conta bancária.
 *
 * @param institution    o banco ou a instituição
 * @param identification agência e número, como o usuário reconhece a conta
 */
public record BankDetails(String institution, String identification) implements AccountDetails {
}
