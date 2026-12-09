package dev.financas.classification.web.rule;

import java.time.YearMonth;

import org.jspecify.annotations.Nullable;

import dev.financas.classification.application.rule.EditRulesUseCase;

/**
 * Uma regra na tela.
 *
 * @param followCount quantas transações seguem a regra
 * @param lastMonth   o último mês em que alguma a seguiu
 * @param position    o lugar dela na ordem em que valem, de 1 em diante
 */
public record RuleEntry(RuleView rule, String label, int followCount, @Nullable YearMonth lastMonth, int position) {

	public static RuleEntry of(EditRulesUseCase.Entry e) {
		return new RuleEntry(RuleView.of(e.rule()), e.label(), e.followCount(), e.lastMonth(), e.position());
	}
}
