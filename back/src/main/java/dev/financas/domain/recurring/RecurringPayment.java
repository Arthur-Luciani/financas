package dev.financas.domain.recurring;

import java.math.BigDecimal;
import java.time.YearMonth;
import java.util.List;

import dev.financas.domain.transaction.Transaction;

/**
 * Um gasto que se repete todo mes.
 *
 * @param groupKey        o que se repete: a regra que da nome, o favorecido ou a chave
 *                        do extrato (ver {@code Classifier#groupKeyOf})
 * @param latest          a ocorrencia mais recente (nome, categoria atual)
 * @param typicalAmount   valor tipico por mes (positivo): a mediana dos meses
 * @param months          meses em que apareceu, em ordem
 * @param occurrences     todas as ocorrencias, em ordem de data
 * @param confident       false com so 2 meses de historico ("provavel")
 */
public record RecurringPayment(String groupKey, Transaction latest, BigDecimal typicalAmount,
		List<YearMonth> months, List<Transaction> occurrences, boolean confident) {
}
