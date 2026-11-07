import { Rule } from '../api/types';
import {
  CONDITION_KINDS,
  RuleForm,
  emptyForm,
  formOf,
  isUsed,
  moveInGroup,
  ruleDescription,
  ruleOf,
  ruleSentence,
  stampShort,
  stampText,
  withCondition,
  withoutCondition,
} from './rule-form';
import { conditionParts } from '../shared/rule-text';

const AURORA: Rule = {
  id: 7,
  priority: 2,
  enabled: true,
  payeeId: null,
  counterpartyOp: 'CONTAINS',
  counterpartyText: 'AURORA',
  descriptionOp: null,
  descriptionText: null,
  channels: ['DEBIT'],
  direction: 'OUT',
  amountMin: 10,
  amountMax: 60,
  dayMin: null,
  dayMax: null,
  accountId: 1,
  document: '12345678000190',
  title: 'Aurora',
  counterAccountId: 2,
  extraordinary: false,
  createdAt: null,
  updatedAt: null,
};

function form(change: Partial<RuleForm>): RuleForm {
  return { ...emptyForm(), ...change };
}

describe('formulário de regra', () => {
  it('ida e volta: a regra vira formulário e o formulário volta a ser a mesma regra', () => {
    const f = formOf(AURORA);
    expect([f.payeeOp, f.payeeText, f.amountOp, f.amountA, f.amountB, f.accountId, f.document]).toEqual([
      'CONTAINS',
      'AURORA',
      'between',
      '10,00',
      '60,00',
      1,
      '12345678000190',
    ]);
    const back = ruleOf(f, 7);
    // o lugar e as datas não são do formulário: quem grava decide
    const notFromTheForm = ['priority', 'createdAt', 'updatedAt'];
    const expected = Object.fromEntries(Object.entries(AURORA).filter(([k]) => !notFromTheForm.includes(k)));
    expect('rule' in back && back.rule).toStrictEqual(expected);
  });

  it('normaliza os textos e lê dia, meio, conta, documento e favorecido cadastrado', () => {
    const r = ruleOf(
      form({
        payeeOp: 'payee',
        payeeId: 3,
        descriptionOp: 'CONTAINS',
        descriptionText: 'pix enviado',
        withDay: true,
        dayA: '1',
        dayB: '10',
        channels: ['PIX'],
        accountId: 1,
        document: '12.345.678/0001-90',
        counterAccountId: 6,
      }),
      null,
    );
    expect(
      'rule' in r && [
        r.rule.payeeId,
        r.rule.descriptionText,
        r.rule.dayMin,
        r.rule.dayMax,
        r.rule.channels,
        r.rule.accountId,
        r.rule.document,
      ],
    ).toEqual([3, 'PIX ENVIADO', 1, 10, ['PIX'], 1, '12345678000190']);
  });

  it('o documento sozinho já separa (qualquer favorecido com aquele CPF/CNPJ)', () => {
    const r = ruleOf(form({ document: '123.456.789-00', counterAccountId: 6 }), null);
    expect('rule' in r && r.rule.document).toBe('12345678900');
  });

  it('o que impede salvar', () => {
    const error = (f: RuleForm): string => {
      const r = ruleOf(f, null);
      return 'error' in r ? r.error : '';
    };
    expect(error(form({ counterAccountId: 6 }))).toContain('qualquer favorecido');
    expect(error(form({ direction: '', counterAccountId: 6 }))).toContain('pelo menos uma condição');
    expect(error(form({ payeeOp: 'payee', counterAccountId: 6 }))).toBe('Escolha o favorecido.');
    expect(error(form({ payeeOp: 'CONTAINS', payeeText: 'ab', counterAccountId: 6 }))).toContain('3 letras');
    expect(error(form({ payeeOp: 'CONTAINS', payeeText: 'aurora' }))).toContain('nome, uma categoria');
    expect(error(form({ amountOp: 'between', amountA: '70', amountB: '50', counterAccountId: 6 }))).toContain('maior');
    expect(error(form({ withDay: true, dayA: '40', dayB: '41', counterAccountId: 6 }))).toContain('entre 1 e 31');
    expect(error(form({ document: 'abc', counterAccountId: 6 }))).toContain('documento');
    // só marcar extraordinário já é um resultado
    expect(error(form({ amountOp: 'min', amountA: '500', extraordinary: true }))).toBe('');
  });
});

describe('a regra lida como frase', () => {
  it('QUANDO o que ela pega, ENTÃO o que ela faz', () => {
    expect(ruleSentence('AURORA · saída · R$ 55,00 → Futebol · Esporte')).toEqual({
      when: 'AURORA · saída · R$ 55,00',
      then: 'Futebol · Esporte',
    });
  });

  it('sem a seta, tudo é o QUANDO', () => {
    expect(ruleSentence('AURORA')).toEqual({ when: 'AURORA', then: '' });
  });

  it('a regra sem efeito pede nome, categoria ou fora da rotina', () => {
    const form: RuleForm = { ...emptyForm(), payeeOp: 'CONTAINS', payeeText: 'AURORA' };
    expect(ruleOf(form, null)).toEqual({ error: 'A regra precisa dar um nome, uma categoria ou marcar fora da rotina.' });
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

describe('desde quando vale (ADR-0033, item 3)', () => {
  const created = '2026-10-23T15:00:00Z';
  const changed = '2026-10-24T15:00:00Z';

  it('criada e mudada depois: as duas datas; na lista, só a da mudança', () => {
    expect(stampText({ createdAt: created, updatedAt: changed })).toBe('desde 23/10/26 · mudou em 24/10/26');
    expect(stampShort({ createdAt: created, updatedAt: changed })).toBe('mudou em 24/10/26');
  });

  it('nunca mudou depois de criada (mesmo dia): só desde quando', () => {
    expect(stampText({ createdAt: created, updatedAt: '2026-10-23T18:00:00Z' })).toBe('desde 23/10/26');
    expect(stampShort({ createdAt: created, updatedAt: created })).toBe('desde 23/10/26');
  });

  it('de antes das datas: só a mudança, ou nada', () => {
    expect(stampText({ createdAt: null, updatedAt: changed })).toBe('mudou em 24/10/26');
    expect(stampShort({ createdAt: null, updatedAt: changed })).toBe('mudou em 24/10/26');
    expect(stampText({ createdAt: null, updatedAt: null })).toBe('');
    expect(stampShort({ createdAt: null, updatedAt: null })).toBe('');
  });
});

describe('o favorecido "é o desta transação"', () => {
  it('vai à parte no pedido e conta como condição de favorecido', () => {
    const r = ruleOf(form({ payeeOp: 'this', title: 'Futebol' }), null);
    if (!('rule' in r)) throw new Error(r.error);
    expect(r.payeeOfTransaction).toBe(true);
    expect(r.rule.payeeId).toBeNull();
    expect(r.rule.counterpartyOp).toBeNull();
    expect(ruleOf(form({ payeeOp: 'payee', payeeId: 4, title: 'Futebol' }), null)).toMatchObject({ payeeOfTransaction: false });
  });
});

describe('as condições em uso', () => {
  it('só as que a regra tem; tirar devolve o padrão e acrescentar põe o valor padrão', () => {
    const f = form({ payeeOp: 'IS', payeeText: 'X', amountOp: 'between', amountA: '1', amountB: '2', withDay: true, document: '123' });
    expect(CONDITION_KINDS.filter((c) => isUsed(f, c.kind)).map((c) => c.kind)).toEqual([
      'payee',
      'document',
      'direction',
      'amount',
      'day',
    ]);
    expect(isUsed(withoutCondition(f, 'amount'), 'amount')).toBe(false);
    expect(withoutCondition(f, 'amount').amountA).toBe('');
    expect(withoutCondition(f, 'day')).toMatchObject({ withDay: false, dayA: '1', dayB: '31' });
    expect(withCondition(emptyForm(), 'amount').amountOp).toBe('eq');
    expect(withCondition(emptyForm(), 'description').descriptionOp).toBe('CONTAINS');
  });
});

describe('a frase do que a regra faz', () => {
  const names = { payee: () => 'Pessoa A', account: () => 'Corrente', category: () => 'Hobbies › Futebol' };

  it('diz o quando e o então', () => {
    const r = ruleOf(
      form({ payeeOp: 'payee', payeeId: 1, channels: ['PIX'], amountOp: 'eq', amountA: '55', title: 'Futebol', counterAccountId: 9 }),
      null,
    );
    if (!('rule' in r)) throw new Error(r.error);
    expect(ruleDescription(r.rule, false, names)).toBe(
      'Quando favorecido é Pessoa A, de R$ 55,00, Pix e saída → nome Futebol e categoria Hobbies › Futebol.',
    );
  });

  it('sem ação, nada', () => {
    expect(ruleDescription({ ...AURORA, title: null, counterAccountId: null, extraordinary: false }, false, names)).toBe('');
  });
});

describe('a condição em prosa', () => {
  it('descrição "começa com" não vira "contém"', () => {
    const r = ruleOf(form({ descriptionOp: 'STARTS_WITH', descriptionText: 'pix', payeeOp: 'IS', payeeText: 'abc', title: 'X' }), null);
    if (!('rule' in r)) throw new Error(r.error);
    expect(conditionParts(r.rule)).toContain('descrição começa com PIX');
  });
});
