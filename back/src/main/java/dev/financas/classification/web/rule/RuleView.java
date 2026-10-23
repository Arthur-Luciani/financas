package dev.financas.classification.web.rule;

import java.math.BigDecimal;
import java.util.Set;

import dev.financas.classification.domain.rule.Direction;
import dev.financas.classification.domain.rule.Rule;
import dev.financas.classification.domain.rule.TextMatch;
import dev.financas.ledger.domain.transaction.Channel;
import org.jspecify.annotations.Nullable;

/**
 * Uma regra como a API mostra e recebe: plana, com as condições de texto em operador e texto. Na
 * entrada, {@code id} e {@code priority} são ignorados (quem grava decide) e {@code enabled} ausente
 * é ligada.
 *
 * @param accountId        a conta do lançamento de fato (condição)
 * @param counterAccountId a conta de contrapartida que a regra dá (ação)
 */
public record RuleView(@Nullable Long id, @Nullable Integer priority, @Nullable Boolean enabled, @Nullable Long payeeId, TextMatch.@Nullable Op counterpartyOp,
		@Nullable String counterpartyText, TextMatch.@Nullable Op descriptionOp, @Nullable String descriptionText, @Nullable Set<Channel> channels,
		@Nullable Direction direction, @Nullable BigDecimal amountMin, @Nullable BigDecimal amountMax, @Nullable Integer dayMin, @Nullable Integer dayMax,
		@Nullable Long accountId, @Nullable String document, @Nullable String title, @Nullable Long counterAccountId, @Nullable Boolean extraordinary) {

	public static RuleView of(Rule r) {
		Rule.Conditions w = r.when();
		TextMatch c = w.counterparty();
		TextMatch d = w.description();
		return new RuleView(r.id(), r.priority(), r.enabled(), w.payeeId(), c == null ? null : c.op(),
				c == null ? null : c.text(), d == null ? null : d.op(), d == null ? null : d.text(), w.channels(),
				w.direction(), w.amountMin(), w.amountMax(), w.dayMin(), w.dayMax(), w.accountId(), w.document(),
				r.then().title(), r.then().counterAccountId(), r.then().extraordinary());
	}

	Rule toDomain() {
		return new Rule(id, 0, enabled == null || enabled,
				new Rule.Conditions(payeeId, TextMatch.of(counterpartyOp, counterpartyText),
						TextMatch.of(descriptionOp, descriptionText), channels, direction, amountMin, amountMax, dayMin,
						dayMax, accountId, document),
				new Rule.Actions(title, counterAccountId, Boolean.TRUE.equals(extraordinary)));
	}
}
