package dev.financas.classification.application;

import java.util.Objects;

import dev.financas.classification.domain.rule.Rule;

/**
 * O que uma decisão gravou, para o aviso dizer (#476): a tela escreve a frase só com isto, e não com o que pediu nem
 * com o que ela tinha antes de salvar. Vale para a correção, a revisão e a regra.
 *
 * @param kind          {@link Kind#ONLY_THIS} (só esta), {@link Kind#PAYEE} (sempre para o favorecido) ou
 *                      {@link Kind#RULE} (uma regra)
 * @param fromAccountId a categoria que esta transação tinha antes, quando a decisão a mudou; nula se ela estava
 *                      pendente ou não mudou de categoria
 * @param accountId     a categoria gravada: a desta transação, em {@code ONLY_THIS}; a do cadastro, em {@code PAYEE} e
 *                      {@code RULE}; nula se a decisão não gravou categoria (só o nome ou a anotação, por exemplo)
 * @param title         o nome que o cadastro dá às próximas (o da regra ou o apelido do favorecido); nulo se não dá
 * @param extraordinary gravou fora da rotina: esta, em {@code ONLY_THIS}; as próximas, em {@code RULE}
 * @param payeeName     o favorecido de quem a lição fala ("as próximas de Fulano"), pelo nome que as telas mostram;
 *                      nulo sem favorecido
 * @param rule          a regra gravada, em {@code RULE}; nula nos outros
 * @param along         quantas transações a alteração mudou além desta (as do "aplicar também" e as pendentes que o
 *                      cadastro passou a classificar)
 */
public record Outcome(Kind kind, Long fromAccountId, Long accountId, String title, boolean extraordinary,
		String payeeName, Rule rule, int along) {

	/** Do que a decisão fala: só desta transação, do favorecido ou de uma regra. */
	public enum Kind {
		ONLY_THIS, PAYEE, RULE
	}

	public Outcome {
		Objects.requireNonNull(kind, "kind must not be null");
		if (along < 0) {
			throw new IllegalArgumentException("A contagem da alteração não é negativa");
		}
	}

	/** Só esta transação: a categoria de antes e a de agora, e o fora da rotina dela. */
	public static Outcome onlyThis(Long fromAccountId, Long accountId, boolean extraordinary) {
		return new Outcome(Kind.ONLY_THIS, fromAccountId, accountId, null, extraordinary, null, null, 0);
	}

	/** O favorecido lembra a categoria (e, na sidebar, o apelido). */
	public static Outcome payee(String payeeName, Long accountId, String title) {
		return new Outcome(Kind.PAYEE, null, accountId, title, false, payeeName, null, 0);
	}

	/** Uma regra gravada: o que ela dá às próximas. */
	public static Outcome rule(Rule rule, String payeeName) {
		Objects.requireNonNull(rule, "rule must not be null");
		Rule.Actions then = rule.then();
		return new Outcome(Kind.RULE, null, then.counterAccountId(), then.title(), then.extraordinary(), payeeName,
				rule, 0);
	}

	/** O mesmo, com a contagem da alteração (que só existe depois de ela fechar). */
	public Outcome withAlong(int count) {
		return new Outcome(kind, fromAccountId, accountId, title, extraordinary, payeeName, rule, count);
	}
}
