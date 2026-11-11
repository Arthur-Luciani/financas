package dev.financas.classification.web.correction;

import org.jspecify.annotations.Nullable;

import dev.financas.classification.application.Outcome;
import dev.financas.classification.web.rule.RuleView;

/**
 * O que uma decisão gravou, para o aviso (#476): a correção, a revisão e a regra devolvem isto, e a tela escreve a
 * frase só com ele.
 *
 * @param kind          {@code ONLY_THIS} (só esta), {@code PAYEE} (sempre para o favorecido) ou {@code RULE} (uma regra)
 * @param fromAccountId a categoria que esta tinha antes, quando a decisão a mudou; nula se estava pendente
 * @param accountId     a categoria gravada (desta, em {@code ONLY_THIS}; do cadastro, nos outros); nula se nenhuma
 * @param title         o nome que o cadastro dá às próximas; nulo se nenhum
 * @param extraordinary gravou fora da rotina (esta, em {@code ONLY_THIS}; as próximas, em {@code RULE})
 * @param payeeName     o favorecido da lição, pelo nome que as telas mostram; nulo sem favorecido
 * @param rule          a regra gravada, em {@code RULE}
 * @param along         quantas transações a alteração mudou além desta
 */
public record OutcomeView(String kind, @Nullable Long fromAccountId, @Nullable Long accountId, @Nullable String title,
		boolean extraordinary, @Nullable String payeeName, @Nullable RuleView rule, int along) {

	public static OutcomeView of(Outcome o) {
		return new OutcomeView(o.kind().name(), o.fromAccountId(), o.accountId(), o.title(), o.extraordinary(),
				o.payeeName(), o.rule() == null ? null : RuleView.of(o.rule()), o.along());
	}
}
