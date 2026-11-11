package dev.financas.history.application;

/**
 * O resultado de um caso de uso que muda algo, com a alteração que ela gravou.
 *
 * @param changeSetId a alteração do histórico; nulo se nada mudou
 */
public record Recorded<T>(T value, Long changeSetId) {
}
