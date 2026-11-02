package dev.financas.classification.application.order;

/**
 * Um email achado na caixa de entrada, como o Cofre o lê: remetente, assunto, data de envio, {@code Message-ID} e o
 * HTML. Existe só durante a rodada; nada além do extraído e do {@code Message-ID} é guardado (ADR-0042).
 */
public record MailMessage(String sender, String subject, java.time.LocalDate sentOn, String messageId, String html) {
}
