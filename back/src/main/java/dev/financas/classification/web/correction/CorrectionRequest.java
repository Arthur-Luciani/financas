package dev.financas.classification.web.correction;

import java.util.Set;

import dev.financas.classification.application.correction.CorrectTransactionUseCase.Command;
import dev.financas.classification.application.correction.CorrectTransactionUseCase.RuleDraft;
import dev.financas.classification.application.correction.CorrectTransactionUseCase.Scope;
import dev.financas.classification.web.rule.RuleRequest;
import org.jspecify.annotations.Nullable;

/**
 * A correção de uma transação como a API recebe (a sidebar, a revisão e a sugestão aceita).
 *
 * @param scope     {@code ONLY_THIS} (padrão), {@code PAYEE} ou {@code RULE}
 * @param accountId a conta de contrapartida; ausente = não mexe
 * @param title     o nome; ausente = não mexe; vazio tira
 * @param rule      as condições, no formato de {@code /api/rules} (sem os campos de ação), em {@code RULE}
 * @param payeeOfTransaction a condição de favorecido é "o favorecido desta transação"; não vem com {@code rule.payeeId}
 */
public record CorrectionRequest(@Nullable Scope scope, @Nullable Long accountId, @Nullable String title, @Nullable String note, @Nullable Boolean extraordinary,
		@Nullable RuleRequest rule, @Nullable Boolean payeeOfTransaction, @Nullable Set<Long> adopt, @Nullable Long aboveRuleId) {

	public Command toCommand(long transactionId) {
		RuleDraft draft = rule == null ? null : draftOf(rule);
		if (scope == Scope.RULE && draft == null) {
			throw new IllegalArgumentException("Informe as condições da regra");
		}
		return new Command(transactionId, scope == null ? Scope.ONLY_THIS : scope, accountId, title, note,
				extraordinary, draft, adopt, aboveRuleId);
	}

	private RuleDraft draftOf(RuleRequest r) {
		if (r.id() != null || r.enabled() != null || r.title() != null || r.counterAccountId() != null
				|| r.extraordinary() != null) {
			throw new IllegalArgumentException(
					"A regra da correção só traz as condições; o nome, a categoria e o fora da rotina vêm da correção");
		}
		boolean ofTransaction = Boolean.TRUE.equals(payeeOfTransaction);
		if (ofTransaction && r.payeeId() != null) {
			throw new IllegalArgumentException("Escolha o favorecido ou \"o desta transação\", não os dois");
		}
		return new RuleDraft(r.payeeId(), ofTransaction, r.counterpartyOp(), r.counterpartyText(), r.descriptionOp(),
				r.descriptionText(), r.channels(), r.direction(), r.amountMin(), r.amountMax(), r.dayMin(), r.dayMax(),
				r.accountId(), r.document());
	}

	/** A correção já preenchida (a sugestão aceita), no formato da entrada. */
	public static CorrectionRequest of(Command c) {
		RuleDraft d = c.rule();
		RuleRequest rule = d == null ? null
				: new RuleRequest(null, null, d.payeeId(), d.counterpartyOp(), d.counterpartyText(), d.descriptionOp(),
						d.descriptionText(), d.channels(), d.direction(), d.amountMin(), d.amountMax(), d.dayMin(),
						d.dayMax(), d.accountId(), d.document(), null, null, null);
		return new CorrectionRequest(c.scope(), c.accountId(), c.title(), c.note(), c.extraordinary(), rule,
				(d != null && d.payeeOfTransaction()) ? Boolean.TRUE : null, c.adopt(),
				c.aboveRuleId());
	}
}
