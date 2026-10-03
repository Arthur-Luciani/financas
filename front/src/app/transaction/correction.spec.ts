import { Draft, conditionError, initialMode, isDirty, planSave, ruleProblem, saveLabel, startDraft } from './correction';
import { MatchedRule, Transaction } from './transaction-api';

/** Uma transacao de Pix de R$ 60 para Pessoa Exemplo, sem categoria; o teste muda o que precisa. */
function tx(over: Partial<Transaction> = {}): Transaction {
  return {
    id: 1,
    date: '2026-08-05',
    purchaseDate: null,
    kind: 'PIX_SENT',
    description: 'PIX ENVIADO',
    counterparty: 'Pessoa Exemplo',
    amount: -60,
    categoryId: null,
    categorySource: null,
    extraordinary: false,
    counterpartyKey: 'PESSOA EXEMPLO',
    rememberByDefault: false,
    note: null,
    title: null,
    name: 'Pessoa Exemplo',
    payeeName: 'Pessoa Exemplo',
    originalName: 'Pessoa Exemplo',
    nameSource: 'ORIGINAL',
    payeeId: null,
    genericPayee: false,
    rawText: null,
    matchedRule: null,
    ...over,
  };
}

const FUTEBOL: MatchedRule = { direction: 'OUT', amountMin: 60, amountMax: 60, description: null, title: 'Futebol', categoryId: 6 };

/** A transacao que ja segue a regra do futebol. */
function futebol(): Transaction {
  return tx({ name: 'Futebol', nameSource: 'RULE', categoryId: 6, categorySource: 'RULE', matchedRule: FUTEBOL });
}

function edit(t: Transaction, change: Partial<Draft>): Draft {
  return { ...startDraft(t), ...change };
}

describe('sidebar de correção', () => {
  describe('ao abrir', () => {
    it('abre em "Só esta" quando a transação não segue nada', () => {
      expect(initialMode(tx())).toBe('only');
      expect(saveLabel(tx(), startDraft(tx()))).toBe('Nada mudou');
    });

    it('abre na regra seguida, com a condição dela', () => {
      const d = startDraft(futebol());
      expect(d.mode).toBe('rule');
      expect(d.amountOp).toBe('eq');
      expect(d.amountA).toBe('60,00');
      expect(isDirty(futebol(), d)).toBe(false);
    });

    it('lê faixa, "até" e "a partir de" da regra seguida', () => {
      const between = startDraft(tx({ matchedRule: { ...FUTEBOL, amountMin: 55, amountMax: 65 }, categorySource: 'RULE' }));
      expect([between.amountOp, between.amountA, between.amountB]).toEqual(['between', '55,00', '65,00']);
      expect(startDraft(tx({ matchedRule: { ...FUTEBOL, amountMin: null, amountMax: 100 } })).amountOp).toBe('max');
      expect(startDraft(tx({ matchedRule: { ...FUTEBOL, amountMin: 50, amountMax: null } })).amountOp).toBe('min');
    });

    it('sem favorecido, sempre "Só esta"', () => {
      expect(initialMode(tx({ counterpartyKey: null, categorySource: 'RULE' }))).toBe('only');
    });
  });

  describe('o que salvar faz', () => {
    it('"Só esta" com categoria nova: correção manual só desta', () => {
      const plan = planSave(tx(), edit(tx(), { categoryId: 7 }));
      expect(plan).toEqual({
        kind: 'only',
        correction: { name: null, nameScope: 'ONLY_THIS', categoryId: 7, extraordinary: false, updateRule: false },
        shownName: 'Pessoa Exemplo',
      });
    });

    it('"Só esta" numa que segue regra: nome e categoria viram escolha manual', () => {
      const t = futebol();
      const plan = planSave(t, edit(t, { mode: 'only' }));
      expect(plan.kind).toBe('only');
      if (plan.kind === 'only') {
        expect(plan.correction.name).toBe('Futebol');
        expect(plan.correction.categoryId).toBe(6);
      }
      expect(saveLabel(t, edit(t, { mode: 'only' }))).toBe('Salvar');
    });

    it('"Regra" sem condição: apelido e categoria padrão do favorecido', () => {
      const plan = planSave(tx(), edit(tx(), { mode: 'rule', name: 'Pessoa', categoryId: 9 }));
      expect(plan).toEqual({
        kind: 'payee',
        correction: { name: 'Pessoa', nameScope: 'PAYEE', categoryId: 9, extraordinary: false, updateRule: true },
        shownName: 'Pessoa',
      });
      expect(saveLabel(tx(), edit(tx(), { mode: 'rule', categoryId: 9 }))).toBe('Criar regra');
    });

    it('"Regra" com valor: cria a regra com nome e categoria', () => {
      const d = edit(tx(), { mode: 'rule', amountOp: 'between', amountA: '55', amountB: '65,00', name: 'Futebol', categoryId: 6 });
      const plan = planSave(tx(), d);
      expect(plan.kind).toBe('rule');
      if (plan.kind === 'rule') {
        expect(plan.rule).toEqual({ amountMin: 55, amountMax: 65, description: null, title: 'Futebol', categoryId: 6, extraordinary: false });
      }
    });

    it('editar a regra seguida diz "Salvar regra"', () => {
      const t = futebol();
      const d = edit(t, { amountOp: 'between', amountA: '55', amountB: '65' });
      expect(isDirty(t, d)).toBe(true);
      expect(saveLabel(t, d)).toBe('Salvar regra');
    });

    it('"55" e "60,00" iguais ao da regra não contam como mudança', () => {
      const t = futebol();
      expect(isDirty(t, edit(t, { amountA: '60' }))).toBe(false);
    });

    it('só com esta descrição vai na condição', () => {
      const plan = planSave(tx(), edit(tx(), { mode: 'rule', withDescription: true, categoryId: 6 }));
      expect(plan.kind === 'rule' && plan.rule.description).toBe('PIX ENVIADO');
    });

    it('nome igual ao do favorecido não vira nome da regra', () => {
      const plan = planSave(tx(), edit(tx(), { mode: 'rule', amountOp: 'eq', amountA: '60', categoryId: 6 }));
      expect(plan.kind === 'rule' && plan.rule.title).toBeNull();
    });
  });

  describe('o que impede salvar', () => {
    it('valor que não se entende, faixa invertida ou que não inclui a transação', () => {
      expect(conditionError(tx(), edit(tx(), { mode: 'rule', amountOp: 'eq', amountA: 'abc' }))).toContain('Não entendi');
      expect(conditionError(tx(), edit(tx(), { mode: 'rule', amountOp: 'between', amountA: '70', amountB: '50' }))).toContain('maior');
      expect(conditionError(tx(), edit(tx(), { mode: 'rule', amountOp: 'max', amountA: '50' }))).toContain('não inclui');
      expect(conditionError(tx(), edit(tx(), { mode: 'rule', amountOp: 'between', amountA: '50', amountB: '' }))).toBe('Falta um dos valores.');
    });

    it('favorecido genérico precisa de condição', () => {
      const t = tx({ genericPayee: true, originalName: 'PIX Marketplace' });
      expect(ruleProblem(t, edit(t, { mode: 'rule', categoryId: 7 }))).toContain('genérico');
    });

    it('regra com condição precisa de nome ou categoria', () => {
      expect(ruleProblem(tx(), edit(tx(), { mode: 'rule', amountOp: 'eq', amountA: '60' }))).toContain('categoria ou dê um nome');
    });

    it('entrada automática: a regra só dá nome', () => {
      const t = tx({ amount: 2000, kind: 'TRANSFER_RECEIVED', categoryId: 99, categorySource: 'AUTO' });
      const d = edit(t, { mode: 'rule', amountOp: 'between', amountA: '1.500', amountB: '2.500' });
      expect(ruleProblem(t, d)).toBe('Dê um nome para a regra.');
      const plan = planSave(t, { ...d, name: 'Salário' });
      expect(plan.kind === 'rule' && plan.rule.categoryId).toBeNull();
      expect(plan.kind === 'rule' && plan.rule.title).toBe('Salário');
    });
  });
});
