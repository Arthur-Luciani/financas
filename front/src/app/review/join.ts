import { JoinKind, JoinSuggestion } from '../api/types';

/**
 * As sugestões de junção (ADR-0014, item 6; R3): duas transações que parecem o mesmo dinheiro
 * visto de dois lados. Aceitar junta (a primeira fica); "não é a mesma coisa" fica lembrado.
 */

const QUESTIONS: Record<JoinKind, string> = {
  TRANSFER: 'É o mesmo dinheiro indo de uma conta sua para outra?',
  ARRIVED: 'É a transferência que você já marcou, chegando na outra conta?',
  REVERSAL: 'É uma devolução: o dinheiro saiu e voltou?',
};

export function joinQuestion(kind: JoinKind): string {
  return QUESTIONS[kind];
}

/** As sugestões em que alguma das duas transações é do mês (todas, sem mês). */
export function suggestionsIn(list: JoinSuggestion[], period: string | null): JoinSuggestion[] {
  return period === null ? list : list.filter((s) => s.first.date.startsWith(period) || s.second.date.startsWith(period));
}
