import { Connection, Overview } from '../api/types';
import { formatBrl, formatDayMonth, formatSignedBrl, monthName } from '../shared/format';

/** Um item do "A fazer" da casca: o que mostrar e para onde ir. */
export interface TodoItem {
  kind: 'review' | 'stale' | 'divergence' | 'connection';
  key: string;
  label: string;
  /** a dica ao passar o mouse */
  title: string;
  /** só na revisão: quantas transações */
  count: number;
  route: (string | number)[];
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
    route: ['/conta', s.accountId],
  }));
  const divergences: TodoItem[] = overview.divergences.map((d) => ({
    kind: 'divergence',
    key: 'divergence-' + d.accountId,
    label: `Saldo do ${d.name} não bate`,
    title:
      `Em ${formatDayMonth(d.date)} o banco diz ${formatSignedBrl(d.balance)} e o Cofre calcula ${formatSignedBrl(d.computed)}` +
      ` (diferença de ${formatSignedBrl(d.difference)}).`,
    count: 0,
    route: ['/conta', d.accountId],
  }));
  const problems: TodoItem[] = connections
    .filter((c) => c.status === 'LOGIN_ERROR' || c.status === 'OUTDATED' || c.credentials === 'MISSING')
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
      route: ['/conexoes'],
    }));
  return [...review, ...stale, ...divergences, ...problems];
}
