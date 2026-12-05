import { PayeeEntry, Rule, RuleEntry } from '../api/types';
import { destinationIds, payeeTags } from './learned';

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
  return { rule: r, label: `regra ${id}`, followCount: 1, lastMonth: '2026-10', position: id, ...over };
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
    rules: [],
    firstDate: '2026-08-01',
    ...over,
  };
}

const TODAY = new Date(2026, 9, 16);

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
