import { Cycle } from '../api/types';
import { capitalize } from '../shared/format';

/**
 * O texto do ciclo no topo do Início (ADR-0027, itens 1 e 3; os textos são os da seção "A história do
 * Cofre" do Fundamentos). O Cofre fala do próprio trabalho em primeira pessoa e trata a pessoa por você.
 */
export interface CycleView {
  /** a última leitura do banco: "Hoje, 09:12" */
  when: string;
  headline: string;
  /** capítulo 1: quantas chegaram (0 em "nada novo") */
  arrived: number;
  arrivedHint: string;
  /** capítulo 2: quantas classifiquei; null em "nada novo" */
  classified: number | null;
  classifiedHint: string;
  /** capítulo 3: faltam para você */
  pending: boolean;
  /** capítulo 4 */
  learnedHint: string;
}

const time = new Intl.DateTimeFormat('pt-BR', { hour: '2-digit', minute: '2-digit' });

function sameDay(a: Date, b: Date): boolean {
  return a.getFullYear() === b.getFullYear() && a.getMonth() === b.getMonth() && a.getDate() === b.getDate();
}

/** "hoje", "ontem" ou "03/10", no fuso do navegador. */
function formatDay(iso: string, now: Date): string {
  const date = new Date(iso);
  const yesterday = new Date(now.getFullYear(), now.getMonth(), now.getDate() - 1);
  if (sameDay(date, now)) return 'hoje';
  if (sameDay(date, yesterday)) return 'ontem';
  return `${String(date.getDate()).padStart(2, '0')}/${String(date.getMonth() + 1).padStart(2, '0')}`;
}

/** "hoje, 09:12", "ontem, 21:04", "03/10, 08:00". */
export function formatDayTime(iso: string, now: Date = new Date()): string {
  return `${formatDay(iso, now)}, ${time.format(new Date(iso))}`;
}

/** "hoje", "ontem", "em 03/10": depois de "Chegaram 9 transações". */
function onDay(iso: string, now: Date): string {
  const day = formatDay(iso, now);
  return day === 'hoje' || day === 'ontem' ? day : `em ${day}`;
}

function transactions(n: number): string {
  return n === 1 ? '1 transação' : `${n} transações`;
}

/**
 * O ciclo em texto. {@code completeMonth} é o mês ("agosto") que ficou completo, quando não há nada para
 * revisar; null para não falar do mês.
 */
export function cycleView(c: Cycle, now: Date, completeMonth: string | null): CycleView {
  const newsAt = c.lastNewsAt!;
  const learnedHint = `${c.learnedTotal === 1 ? 'coisa' : 'coisas'} nesta semana →`;
  const complete = completeMonth ? ` ${capitalize(completeMonth)} está completo.` : '';
  const when = capitalize(formatDayTime(c.lastSyncAt ?? newsAt, now));
  if (c.state === 'NOTHING_NEW') {
    const last = formatDayTime(newsAt, now);
    return {
      when,
      headline: `Nada novo do banco desde ${last}.${complete}`,
      arrived: 0,
      arrivedHint: `última novidade ${last}`,
      classified: null,
      classifiedHint: 'nada para classificar',
      pending: false,
      learnedHint,
    };
  }
  const arrived = `${c.arrived === 1 ? 'Chegou' : 'Chegaram'} ${transactions(c.arrived)} ${onDay(newsAt, now)}`;
  const all = c.classified === c.arrived;
  let headline: string;
  if (all) {
    headline = `${arrived} e classifiquei ${c.arrived === 1 ? 'ela' : 'todas'}.${complete}`;
  } else {
    const classified = c.classified === 0 ? 'Não soube classificar sozinho.' : `Classifiquei ${c.classified} sozinho`;
    if (c.missing > 0) {
      const missing = c.missing === 1 ? 'Falta 1 para você.' : `Faltam ${c.missing} para você.`;
      headline = `${arrived}. ${classified}${c.classified === 0 ? '' : '.'} ${missing}`;
    } else {
      headline = c.classified === 0 ? `${arrived}, e você conferiu todas.${complete}` : `${arrived}. ${classified} e você conferiu o resto.${complete}`;
    }
  }
  return {
    when,
    headline,
    arrived: c.arrived,
    arrivedHint: `${c.arrived === 1 ? 'transação' : 'transações'} do banco`,
    classified: c.classified,
    classifiedHint: all ? 'todas, com o que já sei' : 'sozinho, com o que já sei',
    pending: c.missing > 0,
    learnedHint,
  };
}
