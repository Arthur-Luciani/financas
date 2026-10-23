package dev.financas.classification.web.correction;

import java.math.BigDecimal;
import java.util.Set;

import dev.financas.classification.application.correction.CorrectTransactionUseCase.Command;
import dev.financas.classification.application.correction.CorrectTransactionUseCase.RuleDraft;
import dev.financas.classification.application.correction.CorrectTransactionUseCase.Scope;
import dev.financas.classification.domain.rule.TextMatch;
import dev.financas.ledger.domain.transaction.Channel;
import org.jspecify.annotations.Nullable;

/**
 * A correção de uma transação como a API recebe (a sidebar, a revisão e a sugestão aceita).
 *
 * @param scope     {@code ONLY_THIS} (padrão), {@code PAYEE}, {@code AMOUNT} ou {@code RULE}
 * @param accountId a conta de contrapartida; ausente = não mexe
 * @param title     o nome; ausente = não mexe; vazio tira
 * @param rule      as condições, em {@code RULE}
 */
public record CorrectionRequest(@Nullable Scope scope, @Nullable Long accountId, @Nullable String title, @Nullable String note, @Nullable Boolean extraordinary,
		@Nullable RuleRequest rule, @Nullable Set<Long> adopt, @Nullable Long aboveRuleId) {

	/**
	 * As condições da regra; a direção é sempre a da transação.
	 *
	 * @param byPayee     a condição é "o favorecido desta transação"
	 * @param sameAccount só na conta desta transação
	 */
	public record RuleRequest(@Nullable Boolean byPayee, TextMatch.@Nullable Op counterpartyOp, @Nullable String counterpartyText,
			TextMatch.@Nullable Op descriptionOp, @Nullable String descriptionText, @Nullable Set<Channel> channels, @Nullable BigDecimal amountMin,
			@Nullable BigDecimal amountMax, @Nullable Integer dayMin, @Nullable Integer dayMax, @Nullable Boolean sameAccount, @Nullable String document) {
	}

	public Command toCommand(long transactionId) {
		RuleDraft draft = rule == null ? null
				: new RuleDraft(Boolean.TRUE.equals(rule.byPayee()), rule.counterpartyOp(), rule.counterpartyText(),
						rule.descriptionOp(), rule.descriptionText(), rule.channels(), rule.amountMin(), rule.amountMax(),
						rule.dayMin(), rule.dayMax(), Boolean.TRUE.equals(rule.sameAccount()), rule.document());
		if (scope == Scope.RULE && draft == null) {
			throw new IllegalArgumentException("Informe as condições da regra");
		}
		return new Command(transactionId, scope == null ? Scope.ONLY_THIS : scope, accountId, title, note,
				extraordinary, draft, adopt, aboveRuleId);
	}

	/** A correção já preenchida (a sugestão aceita), no formato da entrada. */
	public static CorrectionRequest of(Command c) {
		RuleDraft d = c.rule();
		RuleRequest rule = d == null ? null
				: new RuleRequest(d.byPayee(), d.counterpartyOp(), d.counterpartyText(), d.descriptionOp(),
						d.descriptionText(), d.channels(), d.amountMin(), d.amountMax(), d.dayMin(), d.dayMax(),
						d.sameAccount(), d.document());
		return new CorrectionRequest(c.scope(), c.accountId(), c.title(), c.note(), c.extraordinary(), rule, c.adopt(),
				c.aboveRuleId());
	}
}
