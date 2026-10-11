package dev.financas.boot.domain.migration;

import java.math.BigDecimal;
import java.util.Set;

/**
 * Uma regra do app antigo (v0), com o vocabulário dele: os tipos do Santander ({@code kinds}) e a
 * categoria no lugar da conta de contrapartida.
 *
 * @param priority a menor vale antes
 * @param kinds    os tipos ({@code PIX_SENT}, {@code DEBIT_CARD}…); vazio = qualquer
 */
public record V0Rule(long id, int priority, boolean enabled, Long payeeId, String counterpartyOp,
		String counterpartyText, String descriptionOp, String descriptionText, Set<String> kinds, String direction,
		BigDecimal amountMin, BigDecimal amountMax, Integer dayMin, Integer dayMax, String title, Long categoryId,
		boolean extraordinary) {

	public V0Rule {
		kinds = kinds == null ? Set.of() : Set.copyOf(kinds);
	}

	public V0Rule withEnabled(boolean newEnabled) {
		return new V0Rule(id, priority, newEnabled, payeeId, counterpartyOp, counterpartyText, descriptionOp,
				descriptionText, kinds, direction, amountMin, amountMax, dayMin, dayMax, title, categoryId,
				extraordinary);
	}

	/** Como a regra aparece no relatório: o nome que ela dá, senão o texto da condição. */
	public String label() {
		String text = title != null ? title : counterpartyText != null ? counterpartyText : descriptionText;
		return "Regra " + id + (text == null ? "" : " (" + text + ")");
	}
}
