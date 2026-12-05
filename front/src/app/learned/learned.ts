import { PayeeEntry, RuleEntry } from '../api/types';
import { isIdle } from '../shared/rule-form';
import { TagTone } from '../shared/ui/tag';

/**
 * O que o Cofre aprendeu (ADR-0027, item 4), sem Angular: as regras de cada favorecido, os filtros e as
 * etiquetas da linha. As regras continuam numa lista global e ordenada (ADR-0012): a tela só as mostra
 * pelo favorecido de que dependem, sem mudar a ordem em que valem.
 */

/** As contas para onde as regras dele levam, sem repetir, na ordem em que valem. */
export function destinationIds(rules: RuleEntry[]): number[] {
  const ids = rules.flatMap((r) => (r.rule.counterAccountId === null ? [] : [r.rule.counterAccountId]));
  return [...new Set(ids)];
}

/** O CNPJ completo do favorecido: o da ficha ou, sem ela, o primeiro documento de 14 dígitos que chega com ele. */
export function ownCnpj(e: PayeeEntry): string | null {
  return e.company?.cnpj ?? e.identifiers.find((i) => i.kind === 'DOCUMENT' && /^\d{14}$/.test(i.value))?.value ?? null;
}

/** "03/08/26 a 09/10/26" (ou só uma data, ou vazio sem transações). */
export function periodText(first: string | null | undefined, last: string | null | undefined): string {
  const day = (iso: string): string => `${iso.slice(8, 10)}/${iso.slice(5, 7)}/${iso.slice(2, 4)}`;
  if (!first || !last) return '';
  return first === last ? day(first) : `${day(first)} a ${day(last)}`;
}

export type LearnedFilter = 'all' | 'withRule' | 'noRule' | 'merge';

export interface PayeeTag {
  label: string;
  tone: TagTone;
  title?: string;
}

/** As etiquetas da linha de um favorecido, com as regras dele. */
export function payeeTags(e: PayeeEntry, rules: RuleEntry[], today: Date): PayeeTag[] {
  const tags: PayeeTag[] = [];
  if (rules.length > 0) tags.push({ label: rules.length === 1 ? '1 regra' : `${rules.length} regras`, tone: 'neutral' });
  if (rules.some((r) => isIdle(r, today))) {
    tags.push({ label: 'Sem uso', tone: 'warn', title: 'Alguma regra dele não foi seguida nos últimos meses' });
  }
  if (e.mergeSuggestions.length > 0) tags.push({ label: 'Juntar?', tone: 'warn' });
  if (e.ruleHint) tags.push({ label: 'Regra sugerida', tone: 'warn', title: e.ruleHint.text });
  return tags;
}
