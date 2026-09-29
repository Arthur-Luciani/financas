package dev.financas.domain.payee;

import java.math.BigDecimal;
import java.util.Locale;

import dev.financas.domain.transaction.Transaction;

/**
 * Regra com condicao de um favorecido (ADR-0008): "saida de exatamente R$ 55 e Futebol",
 * "entrada entre 3.500 e 4.500 e Salario", "descricao TED CONTA SALARIO e Salario".
 *
 * Pelo menos uma condicao (a regra sem condicao e o padrao do favorecido: apelido e
 * categoria padrao) e pelo menos um resultado (nome ou categoria).
 *
 * @param direction   entrada, saida ou nula (qualquer uma)
 * @param amountMin   piso do valor absoluto; nulo = sem piso
 * @param amountMax   teto do valor absoluto; nulo = sem teto. Exato: igual ao piso
 * @param description descricao do extrato ("PIX ENVIADO"), sem diferenciar maiusculas;
 *                    nula = qualquer uma
 * @param title       nome que a regra da; nulo = o do padrao do favorecido
 * @param categoryId  categoria que a regra da; nula = a do padrao do favorecido
 */
public record PayeeRule(Direction direction, BigDecimal amountMin, BigDecimal amountMax, String description,
		String title, Long categoryId) {

	public enum Direction {
		IN, OUT
	}

	public PayeeRule {
		description = description == null || description.isBlank() ? null : description.strip();
		title = title == null || title.isBlank() ? null : title.strip();
		if (direction == null && amountMin == null && amountMax == null && description == null) {
			throw new IllegalArgumentException("A regra precisa de pelo menos uma condição (valor, entrada/saída ou descrição)");
		}
		if (title == null && categoryId == null) {
			throw new IllegalArgumentException("A regra precisa dar um nome ou uma categoria");
		}
		if (title != null && title.length() > Payee.MAX_NICKNAME_LENGTH) {
			throw new IllegalArgumentException("Nome com no máximo " + Payee.MAX_NICKNAME_LENGTH + " caracteres");
		}
		if ((amountMin != null && amountMin.signum() < 0) || (amountMax != null && amountMax.signum() < 0)) {
			throw new IllegalArgumentException("Valores da regra são sem sinal: use entrada/saída");
		}
		if (amountMin != null && amountMax != null && amountMin.compareTo(amountMax) > 0) {
			throw new IllegalArgumentException("O valor mínimo da regra é maior que o máximo");
		}
	}

	/** Regra de valor exato, na direcao da transacao (o "sempre que for R$ 55"). */
	public static PayeeRule exactly(Transaction example, String title, Long categoryId) {
		BigDecimal value = example.amount().abs();
		return new PayeeRule(directionOf(example), value, value, null, title, categoryId);
	}

	public boolean matches(Transaction transaction) {
		if (direction != null && directionOf(transaction) != direction) {
			return false;
		}
		BigDecimal value = transaction.amount().abs();
		if (amountMin != null && value.compareTo(amountMin) < 0) {
			return false;
		}
		if (amountMax != null && value.compareTo(amountMax) > 0) {
			return false;
		}
		return description == null
				|| description.toUpperCase(Locale.ROOT).equals(transaction.description().toUpperCase(Locale.ROOT));
	}

	public static Direction directionOf(Transaction transaction) {
		return transaction.amount().signum() > 0 ? Direction.IN : Direction.OUT;
	}
}
