package dev.financas.boot.domain.migration;

import java.math.BigDecimal;
import java.util.Set;

import dev.financas.classification.domain.rule.Direction;
import dev.financas.ledger.domain.transaction.Channel;

/**
 * Uma regra do app antigo (v0), com os meios já traduzidos dos tipos de lá (a tradução é da infra) e
 * a categoria no lugar da conta de contrapartida.
 *
 * @param priority a menor vale antes
 * @param channels os meios; vazio = qualquer
 * @param direction a direção; nula = qualquer
 */
public record V0Rule(long id, int priority, boolean enabled, Long payeeId, String counterpartyOp,
		String counterpartyText, String descriptionOp, String descriptionText, Set<Channel> channels,
		Direction direction, BigDecimal amountMin, BigDecimal amountMax, Integer dayMin, Integer dayMax, String title,
		Long categoryId, boolean extraordinary) {

	public V0Rule {
		channels = channels == null ? Set.of() : Set.copyOf(channels);
	}

	/** Como a regra aparece no relatório: o nome que ela dá, senão o texto da condição. */
	public String label() {
		String text = title != null ? title : counterpartyText != null ? counterpartyText : descriptionText;
		return "Regra " + id + (text == null ? "" : " (" + text + ")");
	}
}
