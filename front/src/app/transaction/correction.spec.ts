import { CORRENTE, FUTEBOL as FUTEBOL_CATEGORY, MERCADO, RECEITAS, SALDO_INICIAL, counter, fact, transaction } from '../api/testing';
import { Resolution, Rule, Transaction } from '../api/types';
import { describeCondition, normalize } from '../rule/rule-form';
import {
  Condition,
  ruleOfCondition,
  Draft,
  Subject,
  conditionError,
  draftFromSuggestion,
  fixedReason,
  initialMode,
  isDirty,
  planSave,
  previewRequest,
  ruleProblem,
  saveLabel,
  startDraft,
  effectText,
} from './correction';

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

/** A condição sem nada além do favorecido; o teste muda o que precisa. */
const ONLY_PAYEE: Condition = {
  id: null,
  enabled: null,
  title: null,
  counterAccountId: null,
  extraordinary: null,
  payeeId: null,
  payeeOfTransaction: true,
  counterpartyOp: null,
  counterpartyText: null,
  descriptionOp: null,
  descriptionText: null,
  channels: null,
  amountMin: null,
  amountMax: null,
  dayMin: null,
  dayMax: null,
  direction: 'OUT',
  accountId: null,
  document: null,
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
    it('abre em "Só esta" quando a transação não segue nada', () => {
      expect(initialMode(subject())).toBe('only');
      expect(saveLabel(subject(), startDraft(subject()))).toBe('Nada mudou');
    });

    it('abre na regra seguida, com a condição e o resultado dela', () => {
      const d = startDraft(futebol());
      expect(d.mode).toBe('rule');
      expect(d.amountOp).toBe('eq');
      expect(d.amountA).toBe('60,00');
      expect(d.accountId).toBe(FUTEBOL_CATEGORY.id);
      expect(d.name).toBe('Futebol');
      expect(isDirty(futebol(), d)).toBe(false);
    });

    it('lê faixa, "até" e "a partir de" da regra seguida', () => {
      const between = startDraft(futebol({ ...FUTEBOL_RULE, amountMin: 55, amountMax: 65 }));
      expect([between.amountOp, between.amountA, between.amountB]).toEqual(['between', '55,00', '65,00']);
      expect(startDraft(futebol({ ...FUTEBOL_RULE, amountMin: null, amountMax: 100 })).amountOp).toBe('max');
      expect(startDraft(futebol({ ...FUTEBOL_RULE, amountMin: 50, amountMax: null })).amountOp).toBe('min');
    });

    it('escolhida à mão abre em "Só esta", mesmo com apelido', () => {
      const s = subject({ pending: false, source: 'MANUAL', entries: [fact(), counter(MERCADO.id)] }, { nameSource: 'NICKNAME' });
      expect(initialMode(s)).toBe('only');
    });

    it('com a conta padrão do favorecido (sem regra), abre em "Regra"', () => {
      const s = subject({ pending: false, source: 'RULE', entries: [fact(), counter(MERCADO.id)] }, { payeeId: 4 });
      expect(initialMode(s)).toBe('rule');
    });

    it('sem contraparte, sempre "Só esta"', () => {
      const s = subject({ source: 'RULE', entries: [fact({ counterparty: null }), counter()] });
      expect(initialMode(s)).toBe('only');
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
    it('"Só esta" com categoria nova: só a conta, como escolha manual', () => {
      const s = subject();
      const plan = planSave(s, edit(s, { accountId: MERCADO.id }));
      expect(plan.kind).toBe('only');
      expect(plan.correction).toEqual({ scope: 'ONLY_THIS', accountId: MERCADO.id });
      expect(plan.note).toBeNull();
    });

    it('"Só esta" numa que segue regra: nome e conta viram escolha manual', () => {
      const s = futebol();
      const plan = planSave(s, edit(s, { mode: 'only' }));
      expect(plan.correction).toEqual({ scope: 'ONLY_THIS', accountId: FUTEBOL_CATEGORY.id, title: 'Futebol' });
      expect(saveLabel(s, edit(s, { mode: 'only' }))).toBe('Salvar');
    });

    it('"Só esta" leva a anotação e o extraordinário que mudaram', () => {
      const s = subject({ pending: false, source: 'MANUAL', entries: [fact(), counter(MERCADO.id)] });
      const plan = planSave(s, edit(s, { note: 'aula de bateria', extraordinary: true }));
      expect(plan.correction).toEqual({ scope: 'ONLY_THIS', note: 'aula de bateria', extraordinary: true });
    });

    it('"Regra" sem condição: apelido e conta padrão do favorecido', () => {
      const s = subject();
      const plan = planSave(s, edit(s, { mode: 'rule', name: 'Pessoa', accountId: 9 }));
      expect(plan).toEqual({ kind: 'payee', correction: { scope: 'PAYEE', accountId: 9, title: 'Pessoa' }, note: null });
      expect(saveLabel(s, edit(s, { mode: 'rule', accountId: 9 }))).toBe('Criar regra');
    });

    it('"Regra" com valor: a regra com nome, conta e extraordinário explícitos', () => {
      const s = subject();
      const d = edit(s, { mode: 'rule', amountOp: 'between', amountA: '55', amountB: '65,00', name: 'Futebol', accountId: 6 });
      const plan = planSave(s, d);
      expect(plan.kind).toBe('rule');
      expect(plan.correction).toEqual({
        scope: 'RULE',
        ...ruleOfCondition({ ...ONLY_PAYEE, amountMin: 55, amountMax: 65 }),
        accountId: 6,
        title: 'Futebol',
        extraordinary: false,
      });
    });

    it('a anotação nunca vai na regra: sai à parte', () => {
      const s = subject();
      const plan = planSave(s, edit(s, { mode: 'rule', amountOp: 'eq', amountA: '60', accountId: 6, note: 'racha do futebol' }));
      expect(plan.correction.note).toBeUndefined();
      expect(plan.note).toBe('racha do futebol');
    });

    it('editar a regra seguida diz "Salvar regra"', () => {
      const s = futebol();
      const d = edit(s, { amountOp: 'between', amountA: '55', amountB: '65' });
      expect(isDirty(s, d)).toBe(true);
      expect(saveLabel(s, d)).toBe('Salvar regra');
    });

    it('"60" igual ao "60,00" da regra não conta como mudança', () => {
      const s = futebol();
      expect(isDirty(s, edit(s, { amountA: '60' }))).toBe(false);
    });

    it('as condições da regra que a sidebar não mostra (conta, documento) continuam nela', () => {
      const s = futebol({ ...FUTEBOL_RULE, accountId: CORRENTE.id, document: '12345678000190' });
      const plan = planSave(s, edit(s, { amountOp: 'between', amountA: '55', amountB: '65' }));
      expect(plan.correction.rule).toMatchObject({ accountId: CORRENTE.id, document: '12345678000190' });
      expect(isDirty(s, startDraft(s))).toBe(false);
    });

    it('a regra seguida restrita a outra conta que a da transação aberta não conta como mudança', () => {
      const s = futebol({ ...FUTEBOL_RULE, accountId: CORRENTE.id + 100 });
      expect(isDirty(s, startDraft(s))).toBe(false);
    });

    it('descrição "é" ou "contém" vai na condição, normalizada', () => {
      const s = subject();
      const plan = planSave(s, edit(s, { mode: 'rule', descriptionOp: 'IS', accountId: 6 }));
      expect([plan.correction.rule?.descriptionOp, plan.correction.rule?.descriptionText]).toEqual(['IS', 'PIX ENVIADO']);
      const partial = planSave(s, edit(s, { mode: 'rule', descriptionOp: 'CONTAINS', descriptionText: 'pix', accountId: 6 }));
      expect(partial.correction.rule?.descriptionText).toBe('PIX');
    });

    it('"nome contém" troca o favorecido por um trecho do nome (pega as variações)', () => {
      const s = subject({
        entries: [
          fact({
            amount: -36,
            channel: 'DEBIT',
            description: 'MERCADO AURORA',
            counterparty: { name: 'AuroraVilanova', document: null, personType: 'COMPANY', bank: null, branch: null, accountNumber: null },
          }),
          counter(),
        ],
      });
      const d = edit(s, { mode: 'rule', payeeOp: 'CONTAINS', payeeText: 'Aurora', accountId: 2 });
      expect(ruleProblem(s, d)).toBeNull();
      const plan = planSave(s, d);
      const rule = plan.correction.rule!;
      expect(plan.correction.payeeOfTransaction).toBe(false);
      expect(rule).toEqual(
        ruleOfCondition({ ...ONLY_PAYEE, payeeOfTransaction: false, counterpartyOp: 'CONTAINS', counterpartyText: 'AURORA' }).rule,
      );
      expect(plan.correction.title).toBe('');
      expect(describeCondition(rule)).toBe('nome contém AURORA');
    });

    it('meio e dia do mês vão na condição', () => {
      const s = subject();
      const plan = planSave(s, edit(s, { mode: 'rule', withChannel: true, withDay: true, dayA: '1', dayB: '10', accountId: 6 }));
      const rule = plan.correction.rule!;
      expect([rule.channels, rule.dayMin, rule.dayMax]).toEqual([['PIX'], 1, 10]);
      expect(describeCondition(rule)).toBe('Pix · dia 1 a 10');
    });

    it('regra com condição pode marcar extraordinário', () => {
      const s = subject({ entries: [fact({ amount: -645.05 }), counter()] });
      const plan = planSave(s, edit(s, { mode: 'rule', amountOp: 'min', amountA: '500', extraordinary: true, accountId: 7 }));
      expect(plan.correction.extraordinary).toBe(true);
    });

    it('nome igual ao do favorecido não vira nome da regra (vai vazio, para tirar o de antes)', () => {
      const s = subject();
      const plan = planSave(s, edit(s, { mode: 'rule', amountOp: 'eq', amountA: '60', accountId: 6 }));
      expect(plan.correction.title).toBe('');
    });

    it('receita: a regra pode dar nome e categoria de receita', () => {
      const s = subject({ pending: false, source: 'AUTO', entries: [fact({ amount: 2000, channel: 'TED' }), counter(RECEITAS.id, -2000)] });
      const plan = planSave(s, edit(s, { mode: 'rule', amountOp: 'between', amountA: '1.500', amountB: '2.500', name: 'Salário' }));
      expect(plan.correction).toMatchObject({ scope: 'RULE', accountId: RECEITAS.id, title: 'Salário' });
    });
  });

  describe('o que a prévia pede', () => {
    it('em "Só esta" ou com a regra inválida, nada', () => {
      const s = subject();
      expect(previewRequest(s, startDraft(s))).toBeNull();
      expect(previewRequest(s, edit(s, { mode: 'rule', amountOp: 'eq', amountA: 'abc', accountId: 6 }))).toBeNull();
    });

    it('com condição, a regra; sem, o padrão do favorecido', () => {
      const s = subject();
      const rule = previewRequest(s, edit(s, { mode: 'rule', amountOp: 'eq', amountA: '60', accountId: 6 }));
      expect(rule?.scope).toBe('RULE');
      expect(rule?.rule?.amountMin).toBe(60);
      const payee = previewRequest(s, edit(s, { mode: 'rule', name: 'Beltrano', accountId: 9 }));
      expect(payee).toEqual({ scope: 'PAYEE', accountId: 9, title: 'Beltrano' });
    });
  });

  describe('a linha de efeito embaixo da regra', () => {
    const preview = (ids: number[], matchCount = ids.length, classified: number[] = []) => ({
      changes: ids.map((transactionId) => ({ transactionId })),
      classified: classified.map((transactionId) => ({ transactionId })),
      matchCount,
    });

    it('conta as já importadas que mudam além desta, com as manuais adotadas', () => {
      expect(effectText(preview([1, 2]), 1, [])).toBe('Muda também 1 já importada');
      expect(effectText(preview([1, 2, 3]), 1, [9])).toBe('Muda também 3 já importadas');
    });

    it('esta já está como a regra diz: as outras mudam, sem "também"', () => {
      expect(effectText(preview([2, 3]), 1, [])).toBe('Muda 2 já importadas');
      expect(effectText(preview([2]), 1, [])).toBe('Muda 1 já importada');
    });

    it('adotar a própria transação aberta não conta como outra', () => {
      expect(effectText(preview([]), 1, [1])).toBe('Muda só esta');
      expect(effectText(preview([1]), 1, [1])).toBe('Muda só esta');
    });

    it('só esta, ou nada', () => {
      expect(effectText(preview([1]), 1, [])).toBe('Muda só esta');
      expect(effectText(preview([], 0), 1, [])).toBe('Não muda nenhuma transação');
      expect(effectText(preview([], 1), 1, [])).toBe('Nada muda: a transação que ela pega já está assim');
      expect(effectText(preview([], 4), 1, [])).toBe('Nada muda: as 4 que ela pega já estão assim');
    });

    it('as já classificadas que mudariam ficam, a não ser as marcadas (ADR-0033, item 3)', () => {
      expect(effectText(preview([1], 3, [5, 6]), 1, [])).toBe('Muda só esta · 2 já classificadas ficam como estão');
      expect(effectText(preview([1, 2], 4, [5, 6]), 1, [5])).toBe('Muda também 2 já importadas · 1 já classificada fica como está');
      expect(effectText(preview([1], 3, [5, 6]), 1, [5, 6])).toBe('Muda também 2 já importadas');
    });

    it('com já classificadas que mudariam, não diz que as que ela pega "já estão assim"', () => {
      expect(effectText(preview([], 2, [5, 6]), 1, [])).toBe('Nada muda agora · 2 já classificadas ficam como estão');
      expect(effectText(preview([], 1, [5, 6]), 1, [])).toBe('Nada muda agora · 2 já classificadas ficam como estão');
    });

    it('sem a prévia ainda, calculando', () => {
      expect(effectText(null, 1, [])).toBe('Calculando…');
    });
  });

  describe('sugestão de regra', () => {
    it('"nome começa com": a regra vira o trecho do nome, com nome e categoria', () => {
      const s = subject({
        entries: [
          fact({
            amount: -50,
            channel: 'DEBIT',
            counterparty: { name: 'PADARIA MAIO CENTRO', document: null, personType: null, bank: null, branch: null, accountNumber: null },
          }),
          counter(),
        ],
      });
      const d = draftFromSuggestion(s, startDraft(s), {
        scope: 'RULE',
        accountId: 6,
        title: 'Padaria',
        ...ruleOfCondition({ ...ONLY_PAYEE, payeeOfTransaction: false, counterpartyOp: 'STARTS_WITH', counterpartyText: 'PADARIA MAIO' }),
      });
      expect([d.mode, d.payeeOp, d.payeeText, d.name, d.accountId]).toEqual(['rule', 'STARTS_WITH', 'PADARIA MAIO', 'Padaria', 6]);
      const plan = planSave(s, d);
      expect([plan.correction.rule?.counterpartyOp, plan.correction.rule?.counterpartyText, plan.correction.title]).toEqual([
        'STARTS_WITH',
        'PADARIA MAIO',
        'Padaria',
      ]);
    });

    it('valor do favorecido vira "é igual a"; só o favorecido vira o padrão dele', () => {
      const s = subject();
      const person = draftFromSuggestion(s, startDraft(s), {
        scope: 'RULE',
        accountId: 6,
        title: 'Futebol',
        rule: { ...ONLY_PAYEE, amountMin: 60, amountMax: 60 },
      });
      expect([person.payeeOp, person.amountOp, person.amountA]).toEqual(['payee', 'eq', '60,00']);
      const store = draftFromSuggestion(s, startDraft(s), { scope: 'PAYEE', accountId: 7 });
      expect(planSave(s, store).kind).toBe('payee');
    });
  });

  describe('o que impede salvar', () => {
    it('valor que não se entende, faixa invertida ou que não inclui a transação', () => {
      const s = subject();
      expect(conditionError(s, edit(s, { mode: 'rule', amountOp: 'eq', amountA: 'abc' }))).toContain('Não entendi');
      expect(conditionError(s, edit(s, { mode: 'rule', amountOp: 'between', amountA: '70', amountB: '50' }))).toContain('maior');
      expect(conditionError(s, edit(s, { mode: 'rule', amountOp: 'max', amountA: '50' }))).toContain('não inclui');
      expect(conditionError(s, edit(s, { mode: 'rule', amountOp: 'between', amountA: '50', amountB: '' }))).toBe('Falta um dos valores.');
    });

    it('fora da rotina no padrão do favorecido (sem condição) não vale', () => {
      const s = subject();
      expect(ruleProblem(s, edit(s, { mode: 'rule', accountId: 7, extraordinary: true }))).toBe(
        'Para marcar fora da rotina sempre, acrescente uma condição (valor, descrição…).',
      );
    });

    it('fora da rotina na pendente precisa da categoria', () => {
      const s = subject();
      expect(ruleProblem(s, edit(s, { extraordinary: true }))).toBe('Escolha a categoria para marcar como fora da rotina.');
      expect(ruleProblem(s, edit(s, { extraordinary: true, accountId: MERCADO.id }))).toBeNull();
    });

    it('"contém" curto, que não inclui a transação, e "qualquer um" sem outra condição', () => {
      const s = subject();
      expect(conditionError(s, edit(s, { mode: 'rule', payeeOp: 'CONTAINS', payeeText: 'pe' }))).toContain('3 letras');
      expect(conditionError(s, edit(s, { mode: 'rule', payeeOp: 'CONTAINS', payeeText: 'outra' }))).toContain('não contém');
      expect(conditionError(s, edit(s, { mode: 'rule', payeeOp: 'any' }))).toContain('qualquer favorecido');
      expect(conditionError(s, edit(s, { mode: 'rule', withDay: true, dayA: '10', dayB: '20' }))).toContain('dia 5');
      expect(conditionError(s, edit(s, { mode: 'rule', descriptionOp: 'IS', descriptionText: 'TED' }))).toContain('não é');
    });

    it('normaliza como o backend: maiúsculas, sem acento nem pontuação', () => {
      expect(normalize('Área azul / Centro')).toBe('AREA AZUL CENTRO');
    });

    it('regra com condição precisa de nome ou categoria', () => {
      const s = subject();
      expect(ruleProblem(s, edit(s, { mode: 'rule', amountOp: 'eq', amountA: '60' }))).toContain('categoria ou dê um nome');
    });
  });
});
