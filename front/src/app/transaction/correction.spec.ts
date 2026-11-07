import { FUTEBOL as FUTEBOL_CATEGORY, MERCADO, SALDO_INICIAL, counter, fact, transaction } from '../api/testing';
import { Resolution, Rule, Transaction } from '../api/types';
import { Draft, fixedReason, followsRule, isDirty, planSave, problem, saveLabel, staleRule, startDraft } from './correction';
import { Subject } from '../shared/payee';

function resolution(over: Partial<Resolution> = {}): Resolution {
  return {
    transactionId: 1,
    payeeId: null,
    payeeName: 'Pessoa Exemplo',
    name: 'Pessoa Exemplo',
    nameSource: 'REPORTED',
    nameRuleId: null,
    accountRuleId: null,
    extraordinaryRuleId: null,
    followedRuleId: null,
    groupKey: 'payee:PESSOA EXEMPLO',
    ruleAccountId: null,
    ...over,
  };
}

/** Um Pix de R$ 60 para Pessoa Exemplo, pendente; o teste muda o que precisa. */
function subject(t: Partial<Transaction> = {}, r: Partial<Resolution> = {}, rule: Rule | null = null): Subject {
  return { transaction: transaction(t), resolution: resolution(r), rule };
}

const FUTEBOL_RULE: Rule = {
  id: 3,
  priority: 1,
  enabled: true,
  payeeId: 4,
  counterpartyOp: null,
  counterpartyText: null,
  descriptionOp: null,
  descriptionText: null,
  channels: null,
  direction: 'OUT',
  amountMin: 60,
  amountMax: 60,
  dayMin: null,
  dayMax: null,
  accountId: null,
  document: null,
  title: 'Futebol',
  counterAccountId: FUTEBOL_CATEGORY.id,
  extraordinary: false,
  createdAt: null,
  updatedAt: null,
};

/** A transação que já segue a regra do futebol. */
function futebol(rule: Rule = FUTEBOL_RULE): Subject {
  return subject(
    { pending: false, source: 'RULE', entries: [fact(), counter(FUTEBOL_CATEGORY.id)] },
    { payeeId: 4, name: 'Futebol', nameSource: 'RULE', nameRuleId: 3, accountRuleId: 3, followedRuleId: 3 },
    rule,
  );
}

function edit(s: Subject, change: Partial<Draft>): Draft {
  return { ...startDraft(s), ...change };
}

describe('sidebar de correção', () => {
  describe('ao abrir', () => {
    it('abre com o que está gravado e nada para salvar', () => {
      const s = subject();
      const d = startDraft(s);
      expect(d).toEqual({ name: 'Pessoa Exemplo', note: '', accountId: null, extraordinary: false });
      expect(isDirty(s, d)).toBe(false);
      expect(saveLabel(s, d)).toBe('Nada mudou');
    });

    it('numa que segue a regra, abre com o nome e a categoria dela', () => {
      const s = futebol();
      const d = startDraft(s);
      expect(d.accountId).toBe(FUTEBOL_CATEGORY.id);
      expect(d.name).toBe('Futebol');
      expect(isDirty(s, d)).toBe(false);
    });

    it('segue uma regra: pela regra, pela fonte ou pelo nome', () => {
      expect(followsRule(futebol())).toBe(true);
      expect(followsRule(subject({ source: 'RULE' }))).toBe(true);
      expect(followsRule(subject({ source: 'MANUAL' }))).toBe(false);
    });
  });

  describe('o que não se corrige', () => {
    it('saldo de abertura e transação juntada', () => {
      const opening = subject({ entries: [fact({ amount: 100 }), counter(SALDO_INICIAL.id, -100)] });
      expect(fixedReason(opening)).toContain('Saldo de abertura');
      const joined = subject({ pending: false, entries: [fact(), fact({ id: 102, amount: 60, channel: 'REVERSAL' })] });
      expect(fixedReason(joined)).toContain('juntadas');
      expect(fixedReason(subject())).toBeNull();
    });
  });

  describe('o que salvar faz', () => {
    it('categoria nova: só a conta, como escolha manual', () => {
      const s = subject();
      const plan = planSave(s, edit(s, { accountId: MERCADO.id }));
      expect(plan.kind).toBe('only');
      expect(plan.correction).toEqual({ scope: 'ONLY_THIS', accountId: MERCADO.id });
      expect(plan.note).toBeNull();
    });

    it('numa que segue regra: nome e conta viram escolha manual desta', () => {
      const s = futebol();
      const plan = planSave(s, startDraft(s));
      expect(plan.correction).toEqual({ scope: 'ONLY_THIS', accountId: FUTEBOL_CATEGORY.id, title: 'Futebol' });
      expect(isDirty(s, startDraft(s))).toBe(false);
      expect(saveLabel(s, edit(s, { note: 'aula' }))).toBe('Salvar');
    });

    it('leva a anotação e o extraordinário que mudaram', () => {
      const s = subject({ pending: false, source: 'MANUAL', entries: [fact(), counter(MERCADO.id)] });
      const plan = planSave(s, edit(s, { note: 'aula de bateria', extraordinary: true }));
      expect(plan.correction).toEqual({ scope: 'ONLY_THIS', note: 'aula de bateria', extraordinary: true });
    });

    it('nome novo vai como título', () => {
      const s = subject();
      expect(planSave(s, edit(s, { name: ' Futebol ' })).correction).toEqual({ scope: 'ONLY_THIS', title: 'Futebol' });
    });

    it('nunca monta regra: ela nasce no diálogo de regra', () => {
      const s = futebol();
      const plan = planSave(s, edit(s, { name: 'Outro', accountId: MERCADO.id, note: 'x', extraordinary: true }));
      expect(plan.kind).toBe('only');
      expect(plan.correction.rule).toBeUndefined();
      expect(plan.correction.scope).toBe('ONLY_THIS');
    });

    it('saldo de abertura e juntada só aceitam nome e anotação', () => {
      const opening = subject({ entries: [fact({ amount: 100 }), counter(SALDO_INICIAL.id, -100)] });
      const plan = planSave(opening, edit(opening, { accountId: MERCADO.id, note: 'x' }));
      expect(plan.correction).toEqual({ scope: 'ONLY_THIS', note: 'x' });
    });
  });

  describe('a categoria de antes de uma mudança no cadastro (ADR-0033, item 3)', () => {
    it('ficou numa que a regra não dá mais: diz a de hoje', () => {
      const s = subject(
        { source: 'RULE', pending: false, entries: [fact(), counter(FUTEBOL_CATEGORY.id)] },
        { payeeId: 4, ruleAccountId: MERCADO.id },
      );
      expect(staleRule(s)).toEqual({ account: FUTEBOL_CATEGORY.id, today: MERCADO.id });
    });

    it('na conta de hoje, ou sem favorecido cadastrado, não há aviso', () => {
      const same = subject(
        { source: 'RULE', pending: false, entries: [fact(), counter(MERCADO.id)] },
        { payeeId: 4, ruleAccountId: MERCADO.id },
      );
      expect(staleRule(same)).toBeNull();
      const noPayee = subject({ source: 'RULE', pending: false, entries: [fact(), counter(MERCADO.id)] });
      expect(staleRule(noPayee)).toBeNull();
    });
  });

  describe('o que impede salvar', () => {
    it('fora da rotina na pendente precisa da categoria', () => {
      const s = subject();
      expect(problem(s, edit(s, { extraordinary: true }))).toBe('Escolha a categoria para marcar como fora da rotina.');
      expect(problem(s, edit(s, { extraordinary: true, accountId: MERCADO.id }))).toBeNull();
    });
  });
});
