import { PayeeEntry, Rule, RuleEntry } from '../api/types';
import { groupRules, matchesFilter, matchesQuery, moveInGroup, payeeTags } from './learned';

function rule(id: number, payeeId: number | null, over: Partial<RuleEntry> = {}): RuleEntry {
  const r: Rule = {
    id,
    priority: id,
    enabled: true,
    payeeId,
    counterpartyOp: null,
    counterpartyText: null,
    descriptionOp: null,
    descriptionText: null,
    channels: null,
    direction: 'OUT',
    amountMin: null,
    amountMax: null,
    dayMin: null,
    dayMax: null,
    accountId: null,
    document: null,
    title: null,
    counterAccountId: 10,
    extraordinary: false,
  };
  return { rule: r, label: `regra ${id}`, followCount: 1, lastMonth: '2026-10', ...over };
}

function payee(over: Partial<PayeeEntry> & { name: string }): PayeeEntry {
  return {
    id: 1,
    nickname: null,
    defaultAccountId: null,
    self: false,
    generic: false,
    identifiers: [{ kind: 'NAME', value: over.name.toUpperCase() }],
    transactionCount: 1,
    total: -10,
    lastDate: '2026-10-01',
    mergeSuggestions: [],
    ruleIds: [],
    factAccountIds: [],
    ...over,
  };
}

const TODAY = new Date(2026, 9, 16);

describe('as regras agrupadas por favorecido', () => {
  // a ordem global: 1 (geral), 2 (Aurora), 3 (Primor), 4 (geral), 5 (Aurora)
  const RULES = [rule(1, null), rule(2, 7), rule(3, 8), rule(4, null), rule(5, 7)];

  it('as sem favorecido ficam nas gerais, na ordem em que valem', () => {
    expect(groupRules(RULES, [7, 8]).general.map((r) => r.rule.id)).toEqual([1, 4]);
  });

  it('cada favorecido fica com as dele, na ordem em que valem', () => {
    const groups = groupRules(RULES, [7, 8]);
    expect(groups.byPayee.get(7)!.map((r) => r.rule.id)).toEqual([2, 5]);
    expect(groups.byPayee.get(8)!.map((r) => r.rule.id)).toEqual([3]);
  });

  it('o favorecido sem regra fica com a lista vazia', () => {
    expect(groupRules(RULES, [7, 8, 9]).byPayee.get(9)).toEqual([]);
  });

  it('a regra de um favorecido que não está na lista não some: vai para as gerais', () => {
    expect(groupRules(RULES, [7]).general.map((r) => r.rule.id)).toEqual([1, 3, 4]);
  });
});

describe('reordenar entre as regras de um favorecido', () => {
  // ordem global com regras de outros no meio: 2 e 5 são do favorecido
  const ORDER = [1, 2, 3, 4, 5, 6];
  const GROUP = [2, 5];

  it('subir põe a regra logo antes da anterior do grupo', () => {
    expect(moveInGroup(ORDER, GROUP, 5, -1)).toEqual([1, 5, 2, 3, 4, 6]);
  });

  it('descer põe a regra logo depois da seguinte do grupo', () => {
    expect(moveInGroup(ORDER, GROUP, 2, 1)).toEqual([1, 3, 4, 5, 2, 6]);
  });

  it('as outras regras ficam na mesma ordem entre si', () => {
    const others = (ids: number[]) => ids.filter((id) => id !== 5);
    expect(others(moveInGroup(ORDER, GROUP, 5, -1)!)).toEqual(others(ORDER));
  });

  it('a primeira do grupo não sobe e a última não desce', () => {
    expect(moveInGroup(ORDER, GROUP, 2, -1)).toBeNull();
    expect(moveInGroup(ORDER, GROUP, 5, 1)).toBeNull();
  });
});

describe('os filtros', () => {
  it('Com regra: só quem tem alguma regra', () => {
    expect(matchesFilter(payee({ name: 'Aurora', ruleIds: [3] }), 'withRule')).toBe(true);
    expect(matchesFilter(payee({ name: 'Aurora' }), 'withRule')).toBe(false);
  });

  it('Sem categoria padrão: sem a padrão e sem o nome genérico, que não tem padrão', () => {
    expect(matchesFilter(payee({ name: 'Aurora' }), 'noDefault')).toBe(true);
    expect(matchesFilter(payee({ name: 'Aurora', defaultAccountId: 10 }), 'noDefault')).toBe(false);
    expect(matchesFilter(payee({ name: 'PIX MARKETPLACE', generic: true }), 'noDefault')).toBe(false);
  });

  it('Juntar?: só quem tem sugestão de juntar', () => {
    expect(matchesFilter(payee({ name: 'Aurora', mergeSuggestions: [{ payeeId: 2, name: 'Aurora V' }] }), 'merge')).toBe(true);
    expect(matchesFilter(payee({ name: 'Aurora' }), 'merge')).toBe(false);
  });

  it('Todos: todos', () => {
    expect(matchesFilter(payee({ name: 'Aurora' }), 'all')).toBe(true);
  });
});

describe('a busca', () => {
  const aurora = payee({ name: 'Aurora', identifiers: [{ kind: 'NAME', value: 'AURORA VILANOVA' }] });

  it('acha pelo nome, pelo nome do banco e pela categoria padrão, sem diferença de maiúscula', () => {
    expect(matchesQuery(aurora, 'auro', '')).toBe(true);
    expect(matchesQuery(aurora, 'vilanova', '')).toBe(true);
    expect(matchesQuery(aurora, 'restau', 'Restaurantes')).toBe(true);
    expect(matchesQuery(aurora, 'mercado', 'Restaurantes')).toBe(false);
  });

  it('sem texto, acha todos', () => {
    expect(matchesQuery(aurora, '  ', '')).toBe(true);
  });
});

describe('as etiquetas da linha', () => {
  const labels = (e: PayeeEntry, rules: RuleEntry[] = []) => payeeTags(e, rules, TODAY).map((t) => t.label);

  it('sou eu, nome genérico, as regras e o juntar?', () => {
    const e = payee({ name: 'Eu', self: true, generic: true, mergeSuggestions: [{ payeeId: null, name: 'EU 2' }] });
    expect(labels(e, [rule(1, 1)])).toEqual(['sou eu', 'nome genérico', '1 regra', 'juntar?']);
    expect(labels(payee({ name: 'Aurora' }), [rule(1, 1), rule(2, 1)])).toEqual(['2 regras']);
  });

  it('sem uso quando alguma regra ligada dele não é seguida há meses', () => {
    const idle = rule(2, 1, { lastMonth: '2026-06' });
    expect(labels(payee({ name: 'Aurora' }), [rule(1, 1), idle])).toEqual(['2 regras', 'sem uso']);
    const off = rule(3, 1, { lastMonth: null, rule: { ...idle.rule, enabled: false } });
    expect(labels(payee({ name: 'Aurora' }), [off])).toEqual(['1 regra']);
  });

  it('o nome genérico e o sem uso dizem o porquê no title', () => {
    const tags = payeeTags(payee({ name: 'PIX', generic: true }), [rule(1, 1, { lastMonth: null })], TODAY);
    expect(tags.find((t) => t.label === 'nome genérico')!.title).toBe('Não aprendo por este nome');
    expect(tags.find((t) => t.label === 'sem uso')!.tone).toBe('warn');
  });
});
