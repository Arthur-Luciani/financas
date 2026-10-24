import { monthName } from '../shared/format';

/**
 * "Ao escolher": o efeito da escolha antes do clique (ADR-0033, item 6), em linhas. Os números vêm do
 * back (`ReviewItem.alike`, as pendentes que o "Sempre para" leva junto) e batem com a decisão.
 */

/** Uma linha: ✓ o que a escolha faz, · o que fica como está. */
export interface EffectLine {
  done: boolean;
  text: string;
  /** à direita: quantas, ou "daqui para frente" */
  side: string;
}

/** Quantas pendentes iguais num mês que não é o aberto ("julho", "dezembro de 2025"). */
export interface Elsewhere {
  month: string;
  count: number;
}

export interface EffectInput {
  /** a categoria sob o mouse ou marcada; nula = nenhuma ainda */
  target: string | null;
  payee: string;
  /** a transação tem favorecido para lembrar */
  canRemember: boolean;
  /** "Sempre para" */
  remember: boolean;
  /** as iguais na fila do mês aberto */
  here: number;
  elsewhere: Elsewhere[];
  /** o nome digitado, se mudou */
  name?: string | null;
  extraordinary?: boolean;
}

export function effectTitle(target: string | null): string {
  return target ? `Ao escolher ${target}:` : 'Ao escolher a categoria:';
}

export function effectLines(i: EffectInput): EffectLine[] {
  const on = (text: string, side = ''): EffectLine => ({ done: true, text, side });
  const off = (text: string): EffectLine => ({ done: false, text, side: '' });
  const target = i.target ?? 'a categoria escolhida';
  const alike = i.here + i.elsewhere.reduce((n, e) => n + e.count, 0);
  const lines = [on(`Esta transação vai para ${target}`, '1')];
  if (i.canRemember && i.remember) {
    if (alike > 0) {
      const where = [...(i.here > 0 ? [`${i.here} aqui na fila`] : []), ...i.elsewhere.map((e) => `${e.count} em ${e.month}`)];
      lines.push(on(`Pendentes de ${i.payee} também (${where.join(', ')})`, String(alike)));
    }
    lines.push(on(`As próximas de ${i.payee} vêm ${i.target ? `em ${i.target}` : 'na categoria escolhida'}`, 'daqui para frente'));
    lines.push(off('Nada já classificado muda.'));
  } else if (i.canRemember) {
    lines.push(off(`Na próxima de ${i.payee}, eu pergunto de novo.`));
    if (alike > 0) {
      lines.push(off(`As outras pendentes de ${i.payee} continuam na fila.`));
    }
  }
  if (i.name) {
    lines.push(off(`O nome “${i.name}” vale só para esta transação.`));
  }
  if (i.extraordinary) {
    lines.push(off('Fora da rotina vale só para esta transação.'));
  }
  return lines;
}

/** As datas (`yyyy-MM-dd`) fora do mês aberto, contadas por mês, do mais antigo ao mais novo. */
export function elsewhere(dates: string[], period: string | null): Elsewhere[] {
  const year = period?.slice(0, 4);
  const counts = new Map<string, number>();
  for (const date of dates) {
    const month = date.slice(0, 7);
    if (month !== period) {
      counts.set(month, (counts.get(month) ?? 0) + 1);
    }
  }
  return [...counts.entries()]
    .sort(([a], [b]) => a.localeCompare(b))
    .map(([month, count]) => ({
      month: month.startsWith(`${year}-`) ? monthName(month) : `${monthName(month)} de ${month.slice(0, 4)}`,
      count,
    }));
}

/** "1 de dezembro de 2025, 2 de julho e 1 de setembro". */
export function elsewhereText(list: Elsewhere[]): string {
  const parts = list.map((e) => `${e.count} de ${e.month}`);
  return parts.length <= 1 ? (parts[0] ?? '') : `${parts.slice(0, -1).join(', ')} e ${parts.at(-1)}`;
}
