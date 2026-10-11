package dev.financas.boot.domain.migration;

import java.util.Map;
import java.util.Set;

import dev.financas.classification.domain.rule.Direction;
import dev.financas.classification.domain.rule.Rule;
import dev.financas.classification.domain.rule.TextMatch;

/**
 * Uma regra do app antigo nos termos do Livro (ADR-0014, "O que continua igual"): o tipo vira meio
 * ({@link KindChannels}), a categoria vira a conta de contrapartida e o favorecido, o migrado. A
 * categoria "Não é gasto" não existe mais: numa entrada ela vira "Receitas"; numa saída a regra a
 * perde (era transferência ou estorno, que o Livro decide de outro jeito).
 */
public final class RuleTranslator {

	/**
	 * Para onde vai cada referência da regra antiga.
	 *
	 * @param categories      a conta nova de cada categoria antiga, pelo id antigo
	 * @param notSpending     os ids antigos da categoria "Não é gasto"
	 * @param incomeAccountId a conta "Receitas"
	 * @param payees          o favorecido novo de cada antigo, pelo id antigo
	 */
	public record Targets(Map<Long, Long> categories, Set<Long> notSpending, long incomeAccountId,
			Map<Long, Long> payees) {
	}

	public sealed interface Translation permits Translated, Skipped {
	}

	/** A regra nova, ainda sem id nem prioridade; {@code note} diz o que mudou, se algo mudou. */
	public record Translated(Rule rule, String note) implements Translation {
	}

	/** A regra não migra, pelo motivo dado. */
	public record Skipped(String reason) implements Translation {
	}

	private RuleTranslator() {
	}

	public static Translation translate(V0Rule old, Targets targets) {
		Long payeeId = null;
		if (old.payeeId() != null) {
			payeeId = targets.payees().get(old.payeeId());
			if (payeeId == null) {
				return new Skipped("o favorecido da condição não foi migrado");
			}
		}
		KindChannels kinds = KindChannels.of(old.kinds());
		Direction direction = old.direction() != null ? Direction.valueOf(old.direction()) : kinds.direction();
		Long counterAccountId = null;
		String note = null;
		if (old.categoryId() != null && targets.notSpending().contains(old.categoryId())) {
			if (direction == Direction.IN) {
				counterAccountId = targets.incomeAccountId();
				note = "a categoria \"Não é gasto\" virou \"Receitas\"";
			}
			else if (old.title() == null && !old.extraordinary()) {
				return new Skipped("só dava a categoria \"Não é gasto\", que não existe mais, a uma saída");
			}
			else {
				note = "perdeu a categoria \"Não é gasto\" (só vale para entradas)";
			}
		}
		else if (old.categoryId() != null) {
			counterAccountId = targets.categories().get(old.categoryId());
			if (counterAccountId == null) {
				return new Skipped("a categoria dela não foi migrada");
			}
		}
		try {
			Rule.Conditions when = new Rule.Conditions(payeeId, textMatch(old.counterpartyOp(), old.counterpartyText()),
					textMatch(old.descriptionOp(), old.descriptionText()), kinds.channels(), direction, old.amountMin(),
					old.amountMax(), old.dayMin(), old.dayMax(), null, null);
			Rule.Actions then = new Rule.Actions(old.title(), counterAccountId, old.extraordinary());
			return new Translated(Rule.of(when, then).withEnabled(old.enabled()), note);
		}
		catch (IllegalArgumentException e) {
			return new Skipped("o Cofre recusa: " + e.getMessage());
		}
	}

	private static TextMatch textMatch(String op, String text) {
		return op == null ? null : TextMatch.of(TextMatch.Op.valueOf(op), text);
	}
}
