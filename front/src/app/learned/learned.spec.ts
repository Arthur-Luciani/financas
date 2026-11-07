import { PayeeEntry, Rule, RuleEntry } from '../api/types';
import { destinationIds, groupRules, matchesFilter, matchesQuery, payeeTags } from './learned';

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
    createdAt: null,
    updatedAt: null,
  };
  return { rule: r, label: `regra ${id}`, followCount: 1, lastMonth: '2026-10', ...over };
}

function suggestion(
  payeeId: number | null,
  name: string,
  reason: 'TRUNCATED_NAME' | 'SAME_COMPANY',
): PayeeEntry['mergeSuggestions'][number] {
  return {
    payeeId,
    name,
    reason,
    signature: `MERGE:${payeeId ?? name}`,
    cnpj: reason === 'SAME_COMPANY' ? '12345678000270' : null,
    transactionCount: 3,
    firstDate: '2026-08-03',
    lastDate: '2026-10-09',
  };
}

function payee(over: Partial<PayeeEntry> & { name: string }): PayeeEntry {
  return {
    id: 1,
    nameSource: 'REPORTED',
    nickname: null,
    identifiers: [{ kind: 'NAME', value: over.name.toUpperCase(), transactionCount: 2 }],
    transactionCount: 1,
    total: -10,
    lastDate: '2026-10-01',
    mergeSuggestions: [],
    ruleIds: [],
    factAccountIds: [],
    createdAt: null,
    updatedAt: null,
    ruleHint: null,
    company: null,
    firstDate: '2026-08-01',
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

describe('os filtros', () => {
  it('Com regra: só quem tem alguma regra', () => {
    expect(matchesFilter(payee({ name: 'Aurora', ruleIds: [3] }), 'withRule')).toBe(true);
    expect(matchesFilter(payee({ name: 'Aurora' }), 'withRule')).toBe(false);
  });

  it('Sem regra: quem não tem nenhuma', () => {
    expect(matchesFilter(payee({ name: 'Aurora' }), 'noRule')).toBe(true);
    expect(matchesFilter(payee({ name: 'Aurora', ruleIds: [3] }), 'noRule')).toBe(false);
  });

  it('Juntar?: só quem tem sugestão de juntar', () => {
    expect(matchesFilter(payee({ name: 'Aurora', mergeSuggestions: [suggestion(2, 'Aurora V', 'TRUNCATED_NAME')] }), 'merge')).toBe(true);
    expect(matchesFilter(payee({ name: 'Aurora' }), 'merge')).toBe(false);
  });

  it('Todos: todos', () => {
    expect(matchesFilter(payee({ name: 'Aurora' }), 'all')).toBe(true);
  });
});

describe('a busca', () => {
  const aurora = payee({ name: 'Aurora', identifiers: [{ kind: 'NAME', value: 'AURORA VILANOVA', transactionCount: 1 }] });

  it('acha pelo nome, pelo nome do banco e pelas contas das regras, sem diferença de maiúscula', () => {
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

  it('as regras e o juntar?', () => {
    const e = payee({ name: 'Eu', mergeSuggestions: [suggestion(null, 'EU 2', 'TRUNCATED_NAME')] });
    expect(labels(e, [rule(1, 1)])).toEqual(['1 regra', 'Juntar?']);
    expect(labels(payee({ name: 'Aurora' }), [rule(1, 1), rule(2, 1)])).toEqual(['2 regras']);
  });

  it('pede regra? quando o back aponta o favorecido, com o motivo no title; sem isso, nenhuma', () => {
    const hint = {
      signal: 'MIXED_CATEGORIES' as const,
      text: '3 à mão em 2 categorias diferentes nos últimos 90 dias',
      direction: null,
      amountMin: null,
      amountMax: null,
      accountId: null,
      title: null,
      signature: 'NEEDS_RULE:7:MIXED_CATEGORIES',
    };
    const e = payee({ name: 'Aurora', ruleHint: hint });
    expect(labels(e)).toEqual(['Regra sugerida']);
    expect(payeeTags(e, [], TODAY)[0].title).toBe(hint.text);
    expect(labels(payee({ name: 'Aurora' }))).toEqual([]);
  });

  it('sem uso quando alguma regra ligada dele não é seguida há meses', () => {
    const idle = rule(2, 1, { lastMonth: '2026-06' });
    expect(labels(payee({ name: 'Aurora' }), [rule(1, 1), idle])).toEqual(['2 regras', 'Sem uso']);
    const off = rule(3, 1, { lastMonth: null, rule: { ...idle.rule, enabled: false } });
    expect(labels(payee({ name: 'Aurora' }), [off])).toEqual(['1 regra']);
  });

  it('o sem uso avisa', () => {
    const tags = payeeTags(payee({ name: 'PIX' }), [rule(1, 1, { lastMonth: null })], TODAY);
    expect(tags.find((t) => t.label === 'Sem uso')!.tone).toBe('warn');
  });
});

describe('para onde as regras levam', () => {
  const to = (id: number, counterAccountId: number | null): RuleEntry => {
    const e = rule(id, 1);
    return { ...e, rule: { ...e.rule, counterAccountId } };
  };

  it('as contas das regras, sem repetir, na ordem em que valem', () => {
    expect(destinationIds([to(1, 10), to(2, 11), to(3, 10)])).toEqual([10, 11]);
  });

  it('regra que só dá nome ou extraordinário não leva a conta nenhuma', () => {
    expect(destinationIds([to(1, null)])).toEqual([]);
    expect(destinationIds([])).toEqual([]);
  });
});
