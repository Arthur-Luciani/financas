package dev.financas.application.review;

import java.util.List;

/**
 * O que uma decisao na revisao mudou na fila. Desfazer e pelo historico (o lote da
 * decisao, ADR-0010).
 *
 * @param transactionIds as que estavam pendentes e sairam da fila (a escolhida primeiro +
 *                       as do mesmo favorecido que o "lembrar" alcancou)
 * @param remembered     a decisao mexeu no cadastro do favorecido ("lembrar")
 */
public record ReviewResult(List<Long> transactionIds, boolean remembered) {
}
