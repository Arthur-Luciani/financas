import { PayeeEntry, RuleEntry } from '../api/types';
import { isIdle } from '../rule/rule-form';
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

/**
 * A ordem global com a regra trocada de lugar com a vizinha do grupo: subir a põe logo antes da
 * anterior, descer, logo depois da seguinte; as outras ficam na mesma ordem entre si. Null quando não
 * há vizinha para aquele lado.
 */
export function moveInGroup(order: number[], group: number[], id: number, delta: -1 | 1): number[] | null {
  const neighbor = group[group.indexOf(id) + delta];
  if (neighbor === undefined || !group.includes(id)) return null;
  const ids = order.filter((x) => x !== id);
  const at = ids.indexOf(neighbor);
  ids.splice(delta < 0 ? at : at + 1, 0, id);
  return ids;
}

export type LearnedFilter = 'all' | 'withRule' | 'noDefault' | 'merge';

export function matchesFilter(e: PayeeEntry, filter: LearnedFilter): boolean {
  switch (filter) {
    case 'withRule':
      return e.ruleIds.length > 0;
    // o nome genérico não tem categoria padrão de propósito
    case 'noDefault':
      return e.defaultAccountId === null && !e.generic;
    case 'merge':
      return e.mergeSuggestions.length > 0;
    default:
      return true;
  }
}

/** Pelo nome, pelos nomes e documentos com que aparece no banco e pela categoria padrão. */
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
  if (e.self) tags.push({ label: 'sou eu', tone: 'neutral' });
  if (e.generic) tags.push({ label: 'nome genérico', tone: 'neutral', title: 'Não aprendo por este nome' });
  if (rules.length > 0) tags.push({ label: rules.length === 1 ? '1 regra' : `${rules.length} regras`, tone: 'neutral' });
  if (rules.some((r) => isIdle(r, today))) {
    tags.push({ label: 'sem uso', tone: 'warn', title: 'Alguma regra dele não foi seguida nos últimos meses' });
  }
  if (e.mergeSuggestions.length > 0) tags.push({ label: 'juntar?', tone: 'warn' });
  return tags;
}
