import { Connection, Overview } from '../api/types';
import { formatBrl, formatDayMonth, formatSignedBrl, monthName } from '../shared/format';

/** Um item do "A fazer" da casca: o que mostrar e para onde ir. */
export interface TodoItem {
  /** `more`: abre ou fecha os meses a revisar escondidos ({@link withRecentReviews}) */
  kind: 'review' | 'stale' | 'divergence' | 'connection' | 'more';
  key: string;
  label: string;
  /** a dica ao passar o mouse */
  title: string;
  /** só na revisão: quantas transações */
  count: number;
  route: (string | number)[];
  /** a seção da página, quando o destino é uma (a conexão, no Sistema) */
  fragment?: string;
}

/**
 * O "A fazer" (ADR-0014, item 11: cobertura no lugar de meses importados): os meses a revisar, as
 * contas sem dados novos ou nunca conferidas, os saldos que não batem e as conexões que precisam de
 * você, nesta ordem.
 */
export function todoItems(overview: Overview, connections: Connection[], currentYear: number): TodoItem[] {
  const review: TodoItem[] = overview.toReview.map((r) => {
    const year = r.period.slice(0, 4);
    const suffix = Number(year) === currentYear ? '' : ` de ${year}`;
    return {
      kind: 'review',
      key: 'review-' + r.period,
      label: `Revisar ${monthName(r.period)}${suffix}`,
      title: `${r.count} ${r.count === 1 ? 'transação' : 'transações'} · ${formatBrl(r.outflow)} sem categoria`,
      count: r.count,
      route: ['/revisar', r.period],
    };
  });
  const stale: TodoItem[] = overview.stale.map((s) => ({
    kind: 'stale',
    key: 'stale-' + s.accountId,
    label: s.since ? `${s.name} sem dados desde ${formatDayMonth(s.since)}` : `${s.name} nunca conferida`,
    title: s.since
      ? 'A última conferência de saldo é antiga: veja a conexão.'
      : 'A conta tem lançamentos, mas nenhum saldo conferido com o banco.',
    count: 0,
    route: ['/inicio', s.accountId],
  }));
  const divergences: TodoItem[] = overview.divergences.map((d) => ({
    kind: 'divergence',
    key: 'divergence-' + d.accountId,
    label: `Saldo do ${d.name} não bate`,
    title:
      `Em ${formatDayMonth(d.date)} o banco diz ${formatSignedBrl(d.balance)} e o Cofre calcula ${formatSignedBrl(d.computed)}` +
      ` (diferença de ${formatSignedBrl(d.difference)}).`,
    count: 0,
    route: ['/inicio', d.accountId],
  }));
  const problems: TodoItem[] = connections
    .filter(hasProblem)
    .map((c) => ({
      kind: 'connection',
      key: 'connection-' + c.id,
      label:
        c.status === 'LOGIN_ERROR'
          ? 'Conexão com erro de login'
          : c.status === 'OUTDATED'
            ? 'Conexão desatualizada'
            : 'Conexão sem credencial',
      title: c.statusDetail ?? '',
      count: 0,
      route: ['/sistema'],
      fragment: 'conexao',
    }));
  // a fonte parada sem outro problema na conexão (um erro de login já explica a falta de dados)
  const problemIds = new Set(connections.filter(hasProblem).map((c) => c.id));
  const stopped: TodoItem[] = connections
    .filter((c) => c.stoppedForHours !== null && !problemIds.has(c.id))
    .map((c) => ({
      kind: 'connection',
      key: 'stopped-' + c.id,
      label: `Fonte sem atualizar há ${formatStopped(c.stoppedForHours!)}`,
      title: 'O Pluggy não atualizou o banco. Abra o Meu Pluggy, clique em "Atualizar" na conexão e volte para sincronizar.',
      count: 0,
      route: ['/sistema'],
      fragment: 'conexao',
    }));
  return [...review, ...stale, ...divergences, ...problems, ...stopped];
}

function hasProblem(c: Connection): boolean {
  return c.status === 'LOGIN_ERROR' || c.status === 'OUTDATED' || c.credentials === 'MISSING';
}

/** "3 dias" a partir de 2 dias; antes disso, em horas ("40 horas"). */
export function formatStopped(hours: number): string {
  if (hours >= 48) {
    return `${Math.floor(hours / 24)} dias`;
  }
  return `${hours} ${hours === 1 ? 'hora' : 'horas'}`;
}

/** Quantos meses a revisar o "A fazer" mostra fechado. */
export const RECENT_REVIEWS = 3;

/**
 * Com mais de {@link RECENT_REVIEWS} meses a revisar, fechado, só os mais recentes e um "ver todos"
 * no lugar dos outros, para o "A fazer" não crescer sem limite; aberto, todos e um "ver só os
 * recentes". Os outros itens ficam como estão.
 */
export function withRecentReviews(items: TodoItem[], showAll: boolean): TodoItem[] {
  const reviews = items.filter((i) => i.kind === 'review');
  if (reviews.length <= RECENT_REVIEWS) {
    return items;
  }
  const hidden = reviews.slice(0, reviews.length - RECENT_REVIEWS);
  const hiddenCount = hidden.reduce((sum, i) => sum + i.count, 0);
  const toggle: TodoItem = {
    kind: 'more',
    key: 'review-more',
    label: showAll ? `Ver só os ${RECENT_REVIEWS} recentes` : `Ver todos os ${reviews.length} meses`,
    title: showAll
      ? ''
      : `Mais ${hidden.length} ${hidden.length === 1 ? 'mês' : 'meses'} com ${hiddenCount} ${hiddenCount === 1 ? 'transação' : 'transações'} a revisar`,
    count: 0,
    route: [],
  };
  const shown = showAll ? reviews : reviews.slice(-RECENT_REVIEWS);
  return [...shown, toggle, ...items.filter((i) => i.kind !== 'review')];
}
