import { Rule } from '../transaction/transaction-api';
import { RuleForm, emptyForm, formOf, ruleOf } from './rule-form';

const AURORA: Rule = {
  id: 7,
  priority: 2,
  enabled: true,
  payeeId: null,
  counterpartyOp: 'CONTAINS',
  counterpartyText: 'AURORA',
  descriptionOp: null,
  descriptionText: null,
  kinds: ['DEBIT_CARD'],
  direction: 'OUT',
  amountMin: 10,
  amountMax: 60,
  dayMin: null,
  dayMax: null,
  title: 'Aurora',
  categoryId: 2,
  extraordinary: false,
};

function form(change: Partial<RuleForm>): RuleForm {
  return { ...emptyForm(), ...change };
}

describe('formulário de regra', () => {
  it('ida e volta: a regra vira formulário e o formulário volta a ser a mesma regra', () => {
    const f = formOf(AURORA);
    expect([f.payeeOp, f.payeeText, f.amountOp, f.amountA, f.amountB]).toEqual(['CONTAINS', 'AURORA', 'between', '10,00', '60,00']);
    const back = ruleOf(f, 7);
    expect('rule' in back && back.rule).toEqual({ ...AURORA, priority: null });
  });

  it('normaliza os textos e lê dia, tipo e favorecido cadastrado', () => {
    const r = ruleOf(
      form({ payeeOp: 'payee', payeeId: 3, descriptionOp: 'CONTAINS', descriptionText: 'pix enviado', withDay: true, dayA: '1', dayB: '10', kinds: ['PIX_SENT'], categoryId: 6 }),
      null,
    );
    expect('rule' in r && [r.rule.payeeId, r.rule.descriptionText, r.rule.dayMin, r.rule.dayMax, r.rule.kinds]).toEqual([3, 'PIX ENVIADO', 1, 10, ['PIX_SENT']]);
  });

  it('o que impede salvar', () => {
    const error = (f: RuleForm): string => {
      const r = ruleOf(f, null);
      return 'error' in r ? r.error : '';
    };
    expect(error(form({ categoryId: 6 }))).toContain('qualquer favorecido');
    expect(error(form({ direction: '', categoryId: 6 }))).toContain('pelo menos uma condição');
    expect(error(form({ payeeOp: 'payee', categoryId: 6 }))).toBe('Escolha o favorecido.');
    expect(error(form({ payeeOp: 'CONTAINS', payeeText: 'ab', categoryId: 6 }))).toContain('3 letras');
    expect(error(form({ payeeOp: 'CONTAINS', payeeText: 'aurora' }))).toContain('nome, uma categoria');
    expect(error(form({ amountOp: 'between', amountA: '70', amountB: '50', categoryId: 6 }))).toContain('maior');
    expect(error(form({ withDay: true, dayA: '40', dayB: '41', categoryId: 6 }))).toContain('entre 1 e 31');
    // so marcar extraordinario ja e um resultado
    expect(error(form({ amountOp: 'min', amountA: '500', extraordinary: true }))).toBe('');
  });
});
