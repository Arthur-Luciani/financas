package dev.financas.classification.web.rule;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Set;

import dev.financas.classification.domain.rule.Direction;
import dev.financas.classification.domain.rule.Rule;
import dev.financas.classification.domain.rule.TextMatch;
import dev.financas.ledger.domain.transaction.Channel;
import org.jspecify.annotations.Nullable;

/**
 * Uma regra gravada como a API mostra: plana, com as condições de texto em operador e texto. O corpo
 * de criar e editar é o {@link RuleRequest}.
 *
 * @param accountId        a conta do lançamento de fato (condição)
 * @param counterAccountId a conta de contrapartida que a regra dá (ação)
 * @param createdAt        quando foi criada; nulo se antes das datas (ADR-0033, item 3)
 * @param updatedAt        quando o que ela decide mudou pela última vez; nulo se nunca, depois das datas
 */
public record RuleView(long id, int priority, boolean enabled, @Nullable Long payeeId, TextMatch.@Nullable Op counterpartyOp,
		@Nullable String counterpartyText, TextMatch.@Nullable Op descriptionOp, @Nullable String descriptionText, @Nullable Set<Channel> channels,
		@Nullable Direction direction, @Nullable BigDecimal amountMin, @Nullable BigDecimal amountMax, @Nullable Integer dayMin, @Nullable Integer dayMax,
		@Nullable Long accountId, @Nullable String document, @Nullable String title, @Nullable Long counterAccountId, boolean extraordinary,
		@Nullable Instant createdAt, @Nullable Instant updatedAt) {

	public static RuleView of(Rule r) {
		Rule.Conditions w = r.when();
		TextMatch c = w.counterparty();
		TextMatch d = w.description();
		return new RuleView(r.id(), r.priority(), r.enabled(), w.payeeId(), c == null ? null : c.op(),
				c == null ? null : c.text(), d == null ? null : d.op(), d == null ? null : d.text(), w.channels(),
				w.direction(), w.amountMin(), w.amountMax(), w.dayMin(), w.dayMax(), w.accountId(), w.document(),
				r.then().title(), r.then().counterAccountId(), r.then().extraordinary(),
				r.stamp() == null ? null : r.stamp().createdAt(), r.stamp() == null ? null : r.stamp().updatedAt());
	}
}
