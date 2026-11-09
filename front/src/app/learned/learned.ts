import { PayeeEntry, RuleEntry } from '../api/types';
import { isIdle } from '../shared/rule-form';
import { TagTone } from '../shared/ui/tag';

/**
 * O que o Cofre aprendeu (ADR-0027, item 4), sem Angular: as regras de cada favorecido, os filtros e as
 * etiquetas da linha. As regras continuam numa lista global e ordenada (ADR-0012): a tela só as mostra
 * pelo favorecido de que dependem, sem mudar a ordem em que valem.
 */

export interface RuleGroups {
  /** as regras sem favorecido (e as de um favorecido fora da lista), na ordem em que valem */
  general: RuleEntry[];
  /** as regras de cada favorecido da lista, na ordem em que valem */
  byPayee: Map<number, RuleEntry[]>;
}

/** Separa as regras pelo favorecido da condição, mantendo a ordem global dentro de cada grupo. */
export function groupRules(rules: RuleEntry[], payeeIds: Iterable<number>): RuleGroups {
  const byPayee = new Map<number, RuleEntry[]>();
  for (const id of payeeIds) byPayee.set(id, []);
  const general: RuleEntry[] = [];
  for (const r of rules) {
    const group = r.rule.payeeId === null ? undefined : byPayee.get(r.rule.payeeId);
    (group ?? general).push(r);
  }
  return { general, byPayee };
}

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

export function matchesFilter(e: PayeeEntry, filter: LearnedFilter): boolean {
  switch (filter) {
    case 'withRule':
      return e.ruleIds.length > 0;
    case 'noRule':
      return e.ruleIds.length === 0;
    case 'merge':
      return e.mergeSuggestions.length > 0;
    default:
      return true;
  }
}

/** Pelo nome, pelos nomes e documentos com que aparece no banco e pelas contas das regras dele. */
export function matchesQuery(e: PayeeEntry, query: string, categoryLabel: string): boolean {
  const q = query.trim().toLowerCase();
  if (!q) return true;
  return (
    e.name.toLowerCase().includes(q) ||
    e.identifiers.some((i) => i.value.toLowerCase().includes(q)) ||
    categoryLabel.toLowerCase().includes(q)
  );
}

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
