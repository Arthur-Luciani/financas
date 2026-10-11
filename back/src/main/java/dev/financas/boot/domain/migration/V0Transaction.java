package dev.financas.boot.domain.migration;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * Uma transação do app antigo (v0), vinda do PDF. Na migração só serve para aprender os nomes que o
 * Pluggy usa para os favorecidos: nenhuma decisão dela é migrada.
 *
 * @param account      a conta do extrato ({@code santander:0938/01.027295-4})
 * @param amount       com sinal: negativo = saída
 * @param counterparty a contraparte como o PDF trazia
 * @param payeeId      o favorecido cadastrado que a resolução dava a ela; nulo se nenhum
 */
public record V0Transaction(long id, String account, LocalDate postedOn, BigDecimal amount, String counterparty,
		Long payeeId) {
}
