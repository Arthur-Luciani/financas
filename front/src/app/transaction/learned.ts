import { CorrectionScope, Learned, Rule } from '../api/types';
import { formatBrl } from '../shared/format';
import { SavePlan, conditionParts } from './correction';

/**
 * O que o Cofre aprendeu, em frases (ADR-0027, capítulo 4): o "O que eu aprendi nesta semana" do Início e
 * o aviso depois de salvar dizem a mesma coisa do mesmo jeito.
 */

/** Uma correção que vale só para a transação. */
export const ONLY_THIS = 'Só desta vez: na próxima eu pergunto de novo.';

/** Só para a transação porque o nome não ensina nada (pessoa ou nome genérico). */
export const GENERIC_ONLY_THIS = 'Só desta vez: como é uma pessoa ou um nome genérico, na próxima eu pergunto de novo.';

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

/**
 * O nome que as próximas ganham ao lembrar para o favorecido: o dado agora; ou, com o nome apagado (título
 * vazio), o informado pelo banco, como o ENTÃO mostra. Sem nome dado antes (o do favorecido já é o informado),
 * ou sem nome informado, não há o que tirar.
 */
function payeeTitle(forPayee: boolean, title: string | null | undefined, payee: string, reported: string | null): string | null {
  const cleared = forPayee && title === '' && reported !== null && payee !== reported;
  return cleared ? reported : title || null;
}

/**
 * O aviso depois de salvar na sidebar: o que aprendi, ou "só desta vez"; com o que mudou além desta.
 *
 * @param payee    o nome do favorecido antes de salvar (o do QUANDO)
 * @param reported o nome informado pelo banco
 */
export function saveNotice(
  plan: SavePlan,
  payee: string,
  reported: string | null,
  account: string | null,
  changed: number,
): { text: string; detail: string } {
  const c = plan.correction;
  if (plan.kind === 'only') {
    return { text: 'Feito.', detail: plan.generic ? GENERIC_ONLY_THIS : ONLY_THIS };
  }
  const title = payeeTitle(plan.kind === 'payee', c.title, payee, reported);
  const result = lessonResult(account, title, plan.kind === 'rule' && !!c.extraordinary);
  if (!result) {
    // nem categoria, nem nome, nem fora da rotina: nada a aprender (só a anotação, por exemplo)
    return { text: 'Salvo.', detail: alsoChanged(changed) };
  }
  const learned =
    plan.kind === 'rule' ? lesson(c.rule!.byPayee ? payee : null, conditionParts(c.rule!), result) : lesson(payee, [], result);
  return { text: `Aprendi: ${learned}.`, detail: alsoChanged(changed) };
}

/**
 * O aviso depois de responder na Revisar.
 *
 * @param amount  o valor da transação, sem sinal (o "lembrar pelo valor")
 * @param reported o nome informado pelo banco (as próximas ficam com ele quando o nome do favorecido sai)
 * @param generic o favorecido não se lembra (pessoa ou nome genérico)
 * @param extraordinary marcada fora da rotina: a regra de valor a lembra; ao lembrar para o favorecido, vale só para esta
 * @param others  as iguais que saíram da fila junto
 */
export function reviewNotice(r: {
  scope: CorrectionScope;
  payee: string;
  name: string;
  account: string;
  title: string | null;
  amount: number;
  reported: string | null;
  generic: boolean;
  extraordinary: boolean;
  others: number;
}): { title: string; detail: string } {
  if (r.scope === 'ONLY_THIS') {
    return { title: `${r.name} → ${r.account}.`, detail: r.generic ? GENERIC_ONLY_THIS : ONLY_THIS };
  }
  const conditions = r.scope === 'AMOUNT' ? [`de ${formatBrl(Math.abs(r.amount))}`] : [];
  const title = payeeTitle(r.scope === 'PAYEE', r.title, r.payee, r.reported);
  return {
    title: `Aprendi: ${lesson(r.payee, conditions, lessonResult(r.account, title, r.scope === 'AMOUNT' && r.extraordinary))}.`,
    detail: [r.scope === 'PAYEE' && r.extraordinary && 'Fora da rotina só esta.', alsoChanged(r.others)].filter((part) => !!part).join(' '),
  };
}

/** "Mudei também 3 que já estavam aqui."; vazio sem nenhuma. */
export function alsoChanged(count: number): string {
  if (count <= 0) {
    return '';
  }
  return count === 1 ? 'Mudei também 1 que já estava aqui.' : `Mudei também ${count} que já estavam aqui.`;
}

/** Começa com maiúscula e termina com ponto. */
export function sentence(text: string): string {
  return text.charAt(0).toUpperCase() + text.slice(1) + '.';
}
