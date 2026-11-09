import { Connection, Overview } from '../api/types';
import { TodoItem, todoItems, withRecentReviews } from './todo';

function overview(over: Partial<Overview> = {}): Overview {
  return { months: [], lastMonth: '2026-09', toReview: [], stale: [], divergences: [], ...over };
}

function connection(over: Partial<Connection> = {}): Connection {
  return {
    id: 1,
    source: 'PLUGGY',
    itemId: 'item-1',
    status: 'OK',
    statusLabel: 'em dia',
    statusDetail: null,
    lastSyncAt: '2026-10-10T12:00:00Z',
    sourceUpdatedAt: null,
    credentials: 'CONFIGURED',
    credentialsFile: '/home/ana/.financas/pluggy.properties',
    stoppedForHours: null,
    accounts: [],
    ...over,
  };
}

describe('A fazer', () => {
  it('sem nada pendente, vazio', () => {
    expect(todoItems(overview(), [connection()], 2026)).toEqual([]);
  });

  it('um item por mês a revisar, com o ano só quando não é o corrente', () => {
    const items = todoItems(
      overview({
        toReview: [
          { period: '2025-12', count: 3, outflow: 120 },
          { period: '2026-08', count: 12, outflow: 870.5 },
        ],
      }),
      [],
      2026,
    );

    expect(items.map((i) => i.label)).toEqual(['Revisar dezembro de 2025', 'Revisar agosto']);
    expect(items[1]).toMatchObject({ kind: 'review', count: 12, route: ['/revisar', '2026-08'] });
    expect(items[1].title).toBe('12 transações · R$ 870,50 sem categoria');
  });

  it('conta parada, conta nunca conferida e saldo que não bate levam ao Início', () => {
    const items = todoItems(
      overview({
        stale: [
          { accountId: 1, name: 'Banco Santander', since: '2026-10-01' },
          { accountId: 7, name: 'Poupança', since: null },
        ],
        divergences: [{ accountId: 1, name: 'Banco Santander', date: '2026-10-08', balance: 100, computed: 90, difference: 10 }],
      }),
      [],
      2026,
    );

    expect(items.map((i) => i.label)).toEqual([
      'Banco Santander sem dados desde 01/10',
      'Poupança nunca conferida',
      'Saldo do Banco Santander não bate',
    ]);
    expect(items[2].title).toBe('Em 08/10 o banco diz R$ 100,00 e o Cofre calcula R$ 90,00 (diferença de R$ 10,00).');
    expect(items.every((i) => i.route[0] === '/inicio')).toBe(true);
    expect(items[0].route).toEqual(['/inicio', 1]);
  });

  it('na divergência com saldo negativo, o sinal aparece', () => {
    const [item] = todoItems(
      overview({
        divergences: [{ accountId: 1, name: 'Banco Santander', date: '2026-10-08', balance: -100, computed: 100, difference: -200 }],
      }),
      [],
      2026,
    );

    expect(item.title).toBe('Em 08/10 o banco diz −R$ 100,00 e o Cofre calcula R$ 100,00 (diferença de −R$ 200,00).');
  });

  it('conexão com erro, desatualizada ou sem credencial leva à Conexão com o banco, no Sistema', () => {
    const items = todoItems(
      overview(),
      [
        connection({ id: 1, status: 'LOGIN_ERROR', statusLabel: 'erro de login', statusDetail: 'Senha inválida' }),
        connection({ id: 2, status: 'OUTDATED', statusLabel: 'desatualizada' }),
        connection({ id: 3, credentials: 'MISSING' }),
        connection({ id: 4, status: 'UPDATING', statusLabel: 'atualizando' }),
      ],
      2026,
    );

    expect(items.map((i) => i.label)).toEqual(['Conexão com erro de login', 'Conexão desatualizada', 'Conexão sem credencial']);
    expect(items[0].title).toBe('Senha inválida');
    expect(items.every((i) => i.kind === 'connection')).toBe(true);
    expect(items.every((i) => i.route.join() === '/sistema' && i.fragment === 'conexao')).toBe(true);
  });

  it('a fonte parada há mais de 36 h vira um item, em dias a partir de 2; em dia, nada', () => {
    const items = todoItems(
      overview(),
      [
        connection({ id: 1, stoppedForHours: 40 }),
        connection({ id: 2, stoppedForHours: 74 }),
        connection({ id: 3, stoppedForHours: null }),
        connection({ id: 4, stoppedForHours: 90, status: 'LOGIN_ERROR', statusLabel: 'erro de login' }),
      ],
      2026,
    );

    expect(items.map((i) => i.label)).toEqual([
      'Conexão com erro de login',
      'Fonte sem atualizar há 40 horas',
      'Fonte sem atualizar há 3 dias',
    ]);
    expect(items.every((i) => i.route.join() === '/sistema' && i.fragment === 'conexao')).toBe(true);
    expect(items[1].title).toContain('Meu Pluggy');
  });

  it('em ordem: revisar, contas paradas, divergências, conexões', () => {
    const items = todoItems(
      overview({
        toReview: [{ period: '2026-09', count: 1, outflow: 10 }],
        stale: [{ accountId: 1, name: 'Banco Santander', since: '2026-10-01' }],
        divergences: [{ accountId: 1, name: 'Banco Santander', date: '2026-10-08', balance: 1, computed: 2, difference: -1 }],
      }),
      [connection({ status: 'LOGIN_ERROR', statusLabel: 'erro de login' })],
      2026,
    );

    expect(items.map((i) => i.kind)).toEqual(['review', 'stale', 'divergence', 'connection']);
  });

  describe('com muitos meses a revisar', () => {
    const months = ['2026-02', '2026-03', '2026-04', '2026-05', '2026-06'];
    const items = (): TodoItem[] =>
      todoItems(
        overview({
          toReview: months.map((period, i) => ({ period, count: i + 1, outflow: 10 })),
          stale: [{ accountId: 7, name: 'Poupança', since: null }],
        }),
        [],
        2026,
      );

    it('mostra só os 3 mais recentes e o "ver todos" com os escondidos; o resto fica', () => {
      const shown = withRecentReviews(items(), false);

      expect(shown.map((i) => i.label)).toEqual([
        'Revisar abril',
        'Revisar maio',
        'Revisar junho',
        'Ver todos os 5 meses',
        'Poupança nunca conferida',
      ]);
      expect(shown[3]).toMatchObject({ kind: 'more', title: 'Mais 2 meses com 3 transações a revisar' });
    });

    it('aberto, mostra todos e o "ver só os recentes"', () => {
      const shown = withRecentReviews(items(), true);

      expect(shown.filter((i) => i.kind === 'review').length).toBe(5);
      expect(shown[5]).toMatchObject({ kind: 'more', label: 'Ver só os 3 recentes' });
      expect(shown.at(-1)!.label).toBe('Poupança nunca conferida');
    });

    it('com até 3 meses, nada muda', () => {
      const three = todoItems(overview({ toReview: months.slice(0, 3).map((period) => ({ period, count: 1, outflow: 10 })) }), [], 2026);

      expect(withRecentReviews(three, false)).toEqual(three);
    });
  });
});
