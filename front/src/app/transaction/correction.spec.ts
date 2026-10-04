import { Draft, conditionError, describeCondition, draftFromSuggestion, initialMode, isDirty, normalize, planSave, previewRequest, ruleProblem, saveLabel, startDraft } from './correction';
import { Rule, Transaction } from './transaction-api';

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
    nameRuleId: null,
    ...over,
  };
}

const FUTEBOL: Rule = {
  id: 3,
  priority: 1,
  enabled: true,
  payeeId: 4,
  counterpartyOp: null,
  counterpartyText: null,
  descriptionOp: null,
  descriptionText: null,
  kinds: null,
  direction: 'OUT',
  amountMin: 60,
  amountMax: 60,
  dayMin: null,
  dayMax: null,
  title: 'Futebol',
  categoryId: 6,
  extraordinary: false,
};

/** A condicao sem nada alem do favorecido; o teste muda o que precisa. */
const ONLY_PAYEE = {
  byPayee: true,
  counterpartyOp: null,
  counterpartyText: null,
  descriptionOp: null,
  descriptionText: null,
  kinds: null,
  amountMin: null,
  amountMax: null,
  dayMin: null,
  dayMax: null,
};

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

    it('escolhida à mão abre em "Só esta", mesmo com apelido', () => {
      expect(initialMode(tx({ categorySource: 'MANUAL', categoryId: 7, nameSource: 'NICKNAME' }))).toBe('only');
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
        expect(plan.rule).toEqual({ ...ONLY_PAYEE, amountMin: 55, amountMax: 65, title: 'Futebol', categoryId: 6, extraordinary: false });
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

    it('descrição "é" ou "contém" vai na condição, normalizada', () => {
      const plan = planSave(tx(), edit(tx(), { mode: 'rule', descriptionOp: 'IS', categoryId: 6 }));
      expect(plan.kind === 'rule' && [plan.rule.descriptionOp, plan.rule.descriptionText]).toEqual(['IS', 'PIX ENVIADO']);
      const partial = planSave(tx(), edit(tx(), { mode: 'rule', descriptionOp: 'CONTAINS', descriptionText: 'pix', categoryId: 6 }));
      expect(partial.kind === 'rule' && partial.rule.descriptionText).toBe('PIX');
    });

    it('"nome contém" troca o favorecido por um trecho do nome (pega as variações)', () => {
      const t = tx({ kind: 'DEBIT_CARD', description: 'DEBITO VISA ELECTRON BRASIL', counterparty: 'AuroraVilanova', counterpartyKey: 'AURORAVILANOVA', amount: -36 });
      const d = edit(t, { mode: 'rule', payeeOp: 'CONTAINS', payeeText: 'Aurora', categoryId: 2 });
      expect(ruleProblem(t, d)).toBeNull();
      const plan = planSave(t, d);
      expect(plan.kind).toBe('rule');
      if (plan.kind === 'rule') {
        expect(plan.rule).toEqual({ ...ONLY_PAYEE, byPayee: false, counterpartyOp: 'CONTAINS', counterpartyText: 'AURORA', title: null, categoryId: 2, extraordinary: false });
        expect(describeCondition(plan.condition)).toBe('nome contém AURORA');
      }
    });

    it('tipo e dia do mês vão na condição', () => {
      const plan = planSave(tx(), edit(tx(), { mode: 'rule', withKind: true, withDay: true, dayA: '1', dayB: '10', categoryId: 6 }));
      expect(plan.kind === 'rule' && [plan.rule.kinds, plan.rule.dayMin, plan.rule.dayMax]).toEqual([['PIX_SENT'], 1, 10]);
    });

    it('regra com condição pode marcar extraordinário', () => {
      const t = tx({ counterparty: 'Pix Marketplace', counterpartyKey: 'PIX MARKETPLACE', genericPayee: true, amount: -645.05 });
      const d = edit(t, { mode: 'rule', amountOp: 'min', amountA: '500', extraordinary: true, categoryId: 7 });
      const plan = planSave(t, d);
      expect(plan.kind === 'rule' && plan.rule.extraordinary).toBe(true);
    });

    it('nome igual ao do favorecido não vira nome da regra', () => {
      const plan = planSave(tx(), edit(tx(), { mode: 'rule', amountOp: 'eq', amountA: '60', categoryId: 6 }));
      expect(plan.kind === 'rule' && plan.rule.title).toBeNull();
    });
  });

  describe('o que a prévia pede', () => {
    it('em "Só esta" ou com a regra inválida, nada', () => {
      expect(previewRequest(tx(), startDraft(tx()))).toBeNull();
      expect(previewRequest(tx(), edit(tx(), { mode: 'rule', amountOp: 'eq', amountA: 'abc', categoryId: 6 }))).toBeNull();
    });

    it('com condição, a regra; sem, o padrão do favorecido (nome vira apelido)', () => {
      const rule = previewRequest(tx(), edit(tx(), { mode: 'rule', amountOp: 'eq', amountA: '60', categoryId: 6 }));
      expect(rule?.amountMin).toBe(60);
      const payee = previewRequest(tx(), edit(tx(), { mode: 'rule', name: 'Beltrano', categoryId: 9 }));
      expect(payee).toEqual({ ...ONLY_PAYEE, title: 'Beltrano', categoryId: 9, extraordinary: false });
    });
  });

  describe('sugestão de regra', () => {
    it('"nome começa com": a regra vira o trecho do nome, com nome e categoria', () => {
      const t = tx({ kind: 'DEBIT_CARD', counterparty: 'PADARIA MAIO CENTRO', counterpartyKey: 'PADARIA MAIO CENTRO', amount: -50 });
      const d = draftFromSuggestion(t, startDraft(t), {
        byPayee: false,
        counterpartyOp: 'STARTS_WITH',
        counterpartyText: 'PADARIA MAIO',
        amountMin: null,
        amountMax: null,
        title: 'Padaria',
        categoryId: 6,
      });
      expect([d.mode, d.payeeOp, d.payeeText, d.name, d.categoryId]).toEqual(['rule', 'STARTS_WITH', 'PADARIA MAIO', 'Padaria', 6]);
      const plan = planSave(t, d);
      expect(plan.kind === 'rule' && [plan.rule.counterpartyOp, plan.rule.counterpartyText, plan.rule.title]).toEqual(['STARTS_WITH', 'PADARIA MAIO', 'Padaria']);
    });

    it('pessoa com o mesmo valor: regra de valor do favorecido; estabelecimento: o padrão dele', () => {
      const person = draftFromSuggestion(tx(), startDraft(tx()), {
        byPayee: true, counterpartyOp: null, counterpartyText: null, amountMin: 60, amountMax: 60, title: 'Futebol', categoryId: 6,
      });
      expect([person.payeeOp, person.amountOp, person.amountA]).toEqual(['payee', 'eq', '60,00']);
      const store = draftFromSuggestion(tx(), startDraft(tx()), {
        byPayee: true, counterpartyOp: null, counterpartyText: null, amountMin: null, amountMax: null, title: null, categoryId: 7,
      });
      expect(planSave(tx(), store).kind).toBe('payee');
    });
  });

  describe('o que impede salvar', () => {
    it('valor que não se entende, faixa invertida ou que não inclui a transação', () => {
      expect(conditionError(tx(), edit(tx(), { mode: 'rule', amountOp: 'eq', amountA: 'abc' }))).toContain('Não entendi');
      expect(conditionError(tx(), edit(tx(), { mode: 'rule', amountOp: 'between', amountA: '70', amountB: '50' }))).toContain('maior');
      expect(conditionError(tx(), edit(tx(), { mode: 'rule', amountOp: 'max', amountA: '50' }))).toContain('não inclui');
      expect(conditionError(tx(), edit(tx(), { mode: 'rule', amountOp: 'between', amountA: '50', amountB: '' }))).toBe('Falta um dos valores.');
    });

    it('favorecido genérico precisa de condição que separe as compras', () => {
      const t = tx({ genericPayee: true, originalName: 'PIX Marketplace' });
      expect(ruleProblem(t, edit(t, { mode: 'rule', categoryId: 7 }))).toContain('genérico');
      // tipo nao separa: todo PIX Marketplace e Pix
      expect(ruleProblem(t, edit(t, { mode: 'rule', withKind: true, categoryId: 7 }))).toContain('genérico');
    });

    it('extraordinário no padrão do favorecido (sem condição) não vale', () => {
      expect(ruleProblem(tx(), edit(tx(), { mode: 'rule', categoryId: 7, extraordinary: true }))).toContain('extraordinário');
    });

    it('"contém" curto, que não inclui a transação, e "qualquer um" sem outra condição', () => {
      expect(conditionError(tx(), edit(tx(), { mode: 'rule', payeeOp: 'CONTAINS', payeeText: 'pe' }))).toContain('3 letras');
      expect(conditionError(tx(), edit(tx(), { mode: 'rule', payeeOp: 'CONTAINS', payeeText: 'outra' }))).toContain('não contém');
      expect(conditionError(tx(), edit(tx(), { mode: 'rule', payeeOp: 'any' }))).toContain('qualquer favorecido');
      expect(conditionError(tx(), edit(tx(), { mode: 'rule', withDay: true, dayA: '10', dayB: '20' }))).toContain('dia 5');
      expect(conditionError(tx(), edit(tx(), { mode: 'rule', descriptionOp: 'IS', descriptionText: 'TED' }))).toContain('não é');
    });

    it('normaliza como o backend: maiúsculas, sem acento nem pontuação', () => {
      expect(normalize('Área azul / Centro')).toBe('AREA AZUL CENTRO');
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
