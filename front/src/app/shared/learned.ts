import { Correction, Learned, Outcome, Rule } from '../api/types';
import { conditionParts } from './rule-text';

/**
 * O que o Cofre aprendeu, em frases (ADR-0027, capítulo 4): o "O que eu aprendi nesta semana" das Contas e
 * o aviso depois de salvar dizem a mesma coisa do mesmo jeito.
 */

/**
 * O que salvar faz: a correção (uma alteração só) e, fora de "Só esta", a anotação que mudou (ela é só desta
 * transação e vai à parte). A sidebar só monta `only`; o diálogo de regra (ADR-0038) monta `rule`.
 */
export interface SavePlan {
  kind: 'only' | 'payee' | 'rule';
  correction: Correction;
  note: string | null;
}

/** Uma correção que vale só para a transação. */
export const ONLY_THIS = 'Só desta vez: na próxima eu pergunto de novo.';

/** O que acontece com as próximas: "são Mercado", "se chamam Futebol", "ficam fora da rotina". */
export function lessonResult(account: string | null, title: string | null, extraordinary: boolean): string {
  const parts = [account && `são ${account}`, title && `se chamam ${title}`, extraordinary && 'ficam fora da rotina'].filter(
    (part): part is string => !!part,
  );
  return parts.length > 1 ? `${parts.slice(0, -1).join(', ')} e ${parts.at(-1)}` : (parts[0] ?? '');
}

/** "as próximas de Pessoa A de R$ 55,00 são Futebol" (minúscula: quem chama decide o começo da frase). */
export function lesson(payee: string | null, conditions: string[], result: string): string {
  const condition = conditions.join(', ');
  const who = payee ? [`de ${payee}`, condition] : [condition && `com ${condition}`];
  return ['as próximas', ...who, result].filter((part) => !!part).join(' ');
}

/** A regra como lição, com a categoria pelo rótulo da tela. */
export function ruleLesson(rule: Rule, payee: string | null, accountLabel: (id: number) => string): string {
  const account = rule.counterAccountId === null ? null : accountLabel(rule.counterAccountId);
  return lesson(payee, conditionParts(rule), lessonResult(account, rule.title, !!rule.extraordinary));
}

/** Um aprendido da semana numa frase. */
export function learnedSentence(item: Learned, accountLabel: (id: number) => string): string {
  switch (item.kind) {
    case 'RULE_NEW':
    case 'RULE_EDITED':
      return sentence(ruleLesson(item.rule!, item.payeeName, accountLabel));
    case 'DEFAULT_CATEGORY':
      return `${item.payeeName} vai sempre para ${accountLabel(item.accountId!)}.`;
    case 'JOINED':
      return `${item.joinedName} é o mesmo que ${item.payeeName}: juntei os dois.`;
  }
}

/** Um aviso: a frase e o detalhe embaixo dela. */
export interface Notice {
  text: string;
  detail: string;
}

/**
 * O aviso de uma decisão, escrito só com o que o back gravou (#476): o painel da transação, a Revisar, o diálogo e o
 * editor de regra dizem a mesma coisa para a mesma decisão.
 *
 * - Só esta: "Compra: Casa → Mercado." (ou "Compra → Mercado." se era pendente) e "Só desta vez…", com "Fora da
 *   rotina." quando ela foi marcada agora; sem categoria (só o nome ou a anotação), "Salvo.".
 * - Regra ou favorecido: "Aprendi: as próximas de Fulano são Mercado."; sem nada a ensinar, "Regra salva.".
 * - Em todos, "Mudei também N transações junto." quando a alteração mudou outras.
 *
 * @param name o nome com que a transação ficou (o da resolução na resposta); nulo sem transação (o editor de regra)
 */
export function outcomeNotice(o: Outcome, name: string | null, accountLabel: (id: number) => string): Notice {
  const account = o.accountId == null ? null : accountLabel(o.accountId);
  if (o.kind === 'ONLY_THIS') {
    const from = o.fromAccountId == null ? null : accountLabel(o.fromAccountId);
    const who = name || 'Esta';
    const text = account === null ? 'Salvo.' : from === null ? `${who} → ${account}.` : `${who}: ${from} → ${account}.`;
    return { text, detail: joined([ONLY_THIS, o.extraordinary && 'Fora da rotina.', alsoChanged(o.along)]) };
  }
  const result = lessonResult(account, o.title ?? null, o.kind === 'RULE' && o.extraordinary);
  if (!result) {
    // nem categoria, nem nome, nem fora da rotina: nada a aprender
    return { text: o.kind === 'RULE' ? 'Regra salva.' : 'Salvo.', detail: alsoChanged(o.along) };
  }
  const conditions = o.rule ? conditionParts(o.rule) : [];
  return { text: `Aprendi: ${lesson(o.payeeName ?? null, conditions, result)}.`, detail: alsoChanged(o.along) };
}

/** "Mudei também 3 transações junto."; vazio sem nenhuma. Conta tudo o que a alteração mudou além desta (o Desfazer volta). */
export function alsoChanged(count: number): string {
  if (count <= 0) {
    return '';
  }
  return count === 1 ? 'Mudei também 1 transação junto.' : `Mudei também ${count} transações junto.`;
}

/** As partes que existem, separadas por espaço. */
function joined(parts: (string | false | null)[]): string {
  return parts.filter((part): part is string => !!part).join(' ');
}

/** Começa com maiúscula e termina com ponto. */
export function sentence(text: string): string {
  return text.charAt(0).toUpperCase() + text.slice(1) + '.';
}
