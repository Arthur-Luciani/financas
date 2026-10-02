package dev.financas.presentation.web;

/**
 * Resposta de uma acao que muda decisoes: quantas transacoes mudaram e o lote do historico
 * (ADR-0010), que a tela usa para oferecer "Desfazer". {@code batchId} nulo = nada mudou.
 */
public record ChangeResponse(int changed, Long batchId) {
}
