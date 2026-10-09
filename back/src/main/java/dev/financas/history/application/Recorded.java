package dev.financas.history.application;

/**
 * O resultado de um caso de uso que muda algo, com o lote que ele gravou.
 *
 * @param batchId o lote do histórico; nulo se nada mudou
 */
public record Recorded<T>(T value, Long batchId) {
}
