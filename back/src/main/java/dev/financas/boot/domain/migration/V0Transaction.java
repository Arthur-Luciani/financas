package dev.financas.boot.domain.migration;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * Uma transação do app antigo (v0). Na migração só serve para aprender os nomes que a fonte usa para
 * os favorecidos: nenhuma decisão dela é migrada.
 *
 * @param account      o número da conta ({@code 01.027295-4}), sem banco nem agência
 * @param amount       com sinal: negativo = saída
 * @param counterparty a contraparte como o app antigo guardava
 * @param payeeId      o favorecido cadastrado que a resolução dava a ela; nulo se nenhum
 */
public record V0Transaction(long id, String account, LocalDate postedOn, BigDecimal amount, String counterparty,
		Long payeeId) {
}
