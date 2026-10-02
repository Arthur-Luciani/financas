package dev.financas.domain.statement;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Objects;

import dev.financas.domain.transaction.TransactionKind;

/**
 * Uma linha de movimentacao lida do extrato, antes de virar {@code Transaction}.
 *
 * @param postingDate    data em que o banco lancou a movimentacao na conta
 * @param kind           natureza (debito, Pix enviado, ...)
 * @param description    texto do banco para o tipo (ex.: "DEBITO VISA ELECTRON BRASIL")
 * @param counterparty   estabelecimento/favorecido (ex.: "GIASSI SUPERMERCA"); pode ser nulo
 * @param purchaseDate   data real da compra no debito (o banco pode lancar dias depois); nula
 *                       quando o extrato nao informa (Pix, TED, ...)
 * @param documentNumber numero do documento no extrato; nulo quando o banco mostra "-"
 * @param amount         valor com sinal: negativo = saida, positivo = entrada
 * @param balanceAfter   saldo impresso ao fim do dia, so na ultima linha do dia; senao nulo
 * @param rawText        as linhas do extrato desta movimentacao, como sairam do PDF
 */
public record StatementLine(LocalDate postingDate, TransactionKind kind, String description, String counterparty,
		LocalDate purchaseDate, String documentNumber, BigDecimal amount, BigDecimal balanceAfter, String rawText) {

	public StatementLine {
		Objects.requireNonNull(postingDate, "postingDate must not be null");
		Objects.requireNonNull(kind, "kind must not be null");
		Objects.requireNonNull(description, "description must not be null");
		Objects.requireNonNull(amount, "amount must not be null");
	}
}
