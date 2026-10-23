package dev.financas.classification.web.rule;

import java.math.BigDecimal;
import java.util.Set;

import dev.financas.classification.domain.rule.Direction;
import dev.financas.classification.domain.rule.Rule;
import dev.financas.classification.domain.rule.TextMatch;
import dev.financas.ledger.domain.transaction.Channel;
import org.jspecify.annotations.Nullable;

/**
 * O corpo de criar, editar e pré-visualizar uma regra: plano, com as condições de texto em operador e
 * texto. A {@code priority} não vem (quem grava decide), {@code enabled} ausente é ligada e o
 * {@code id} só conta na prévia de edição ou exclusão (no {@code PUT}, vale o do caminho).
 *
 * @param accountId        a conta do lançamento de fato (condição)
 * @param counterAccountId a conta de contrapartida que a regra dá (ação)
 */
public record RuleRequest(@Nullable Long id, @Nullable Boolean enabled, @Nullable Long payeeId, TextMatch.@Nullable Op counterpartyOp,
		@Nullable String counterpartyText, TextMatch.@Nullable Op descriptionOp, @Nullable String descriptionText, @Nullable Set<Channel> channels,
		@Nullable Direction direction, @Nullable BigDecimal amountMin, @Nullable BigDecimal amountMax, @Nullable Integer dayMin, @Nullable Integer dayMax,
		@Nullable Long accountId, @Nullable String document, @Nullable String title, @Nullable Long counterAccountId, @Nullable Boolean extraordinary) {

	Rule toDomain() {
		return new Rule(id, 0, enabled == null || enabled,
				new Rule.Conditions(payeeId, TextMatch.of(counterpartyOp, counterpartyText),
						TextMatch.of(descriptionOp, descriptionText), channels, direction, amountMin, amountMax, dayMin,
						dayMax, accountId, document),
				new Rule.Actions(title, counterAccountId, Boolean.TRUE.equals(extraordinary)));
	}
}
