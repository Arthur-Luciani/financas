import { Learned, Outcome, Rule } from '../api/types';
import { ONLY_THIS, alsoChanged, learnedSentence, lesson, lessonResult, outcomeNotice, ruleLesson } from './learned';

const LABELS: Record<number, string> = { 6: 'Hobbies › Futebol', 7: 'Mercado' };
const label = (id: number) => LABELS[id] ?? `conta ${id}`;

function rule(over: Partial<Rule> = {}): Rule {
  return {
    id: 1,
    priority: 1,
    enabled: true,
    payeeId: 3,
    counterpartyOp: null,
    counterpartyText: null,
    descriptionOp: null,
    descriptionText: null,
    channels: null,
    direction: 'OUT',
    amountMin: 55,
    amountMax: 55,
    dayMin: null,
    dayMax: null,
    accountId: null,
    document: null,
    title: null,
    counterAccountId: 6,
    extraordinary: false,
    createdAt: null,
    updatedAt: null,
    ...over,
  };
}

function learned(over: Partial<Learned>): Learned {
  return {
    kind: 'RULE_NEW',
    at: '2026-10-10T12:00:00Z',
    rule: null,
    payeeId: null,
    payeeName: null,
    accountId: null,
    joinedName: null,
    ...over,
  };
}

describe('o que o Cofre aprendeu, em frases', () => {
  it('a regra do favorecido com valor', () => {
    expect(lesson('Pessoa A', ['de R$ 55,00'], lessonResult('Hobbies › Futebol', null, false))).toBe(
      'as próximas de Pessoa A de R$ 55,00 são Hobbies › Futebol',
    );
  });

  it('sem favorecido, as condições vêm com "com"', () => {
    expect(lesson(null, ['descrição contém UBER'], lessonResult('Transporte', null, false))).toBe(
      'as próximas com descrição contém UBER são Transporte',
    );
  });

  it('o resultado junta categoria, nome e fora da rotina', () => {
    expect(lessonResult('Hobbies › Futebol', 'Futebol', true)).toBe('são Hobbies › Futebol, se chamam Futebol e ficam fora da rotina');
    expect(lessonResult(null, 'Futebol', false)).toBe('se chamam Futebol');
    expect(lessonResult(null, null, true)).toBe('ficam fora da rotina');
  });

  it('a regra que veio do back, com as condições dela', () => {
    expect(ruleLesson(rule(), 'Pessoa A', label)).toBe('as próximas de Pessoa A de R$ 55,00 são Hobbies › Futebol');
    expect(
      ruleLesson(
        rule({ payeeId: null, descriptionOp: 'CONTAINS', descriptionText: 'FUTEBOL', amountMin: null, amountMax: null, channels: ['PIX'] }),
        null,
        label,
      ),
    ).toBe('as próximas com descrição contém FUTEBOL, Pix são Hobbies › Futebol');
    expect(
      ruleLesson(rule({ payeeId: null, counterpartyOp: 'IS', counterpartyText: 'POSTO', amountMin: null, amountMax: null }), null, label),
    ).toBe('as próximas com nome é POSTO são Hobbies › Futebol');
  });

  it('cada tipo de aprendido numa frase', () => {
    expect(learnedSentence(learned({ rule: rule(), payeeName: 'Pessoa A', accountId: 6 }), label)).toBe(
      'As próximas de Pessoa A de R$ 55,00 são Hobbies › Futebol.',
    );
    expect(learnedSentence(learned({ kind: 'DEFAULT_CATEGORY', payeeId: 4, payeeName: 'Mercado Bom Preço', accountId: 7 }), label)).toBe(
      'Mercado Bom Preço vai sempre para Mercado.',
    );
    expect(learnedSentence(learned({ kind: 'JOINED', payeeId: 5, payeeName: 'Posto Central', joinedName: 'POSTO CENTRAL 2' }), label)).toBe(
      'POSTO CENTRAL 2 é o mesmo que Posto Central: juntei os dois.',
    );
  });

  it('o que mudou além desta: tudo o que a alteração mudou', () => {
    expect(alsoChanged(0)).toBe('');
    expect(alsoChanged(1)).toBe('Mudei também 1 transação junto.');
    expect(alsoChanged(3)).toBe('Mudei também 3 transações junto.');
  });

  it('só desta vez', () => {
    expect(ONLY_THIS).toBe('Só desta vez: na próxima eu pergunto de novo.');
  });

  /** O aviso de uma decisão, só com o que o back gravou (#476): o mesmo no painel, na Revisar e no diálogo de regra. */
  describe('outcomeNotice', () => {
    const base: Outcome = {
      kind: 'ONLY_THIS',
      fromAccountId: null,
      accountId: null,
      title: null,
      extraordinary: false,
      payeeName: null,
      rule: null,
      along: 0,
    };

    it('só esta, saindo da pendência: o nome e a categoria', () => {
      expect(outcomeNotice({ ...base, accountId: 7 }, 'Compra', label)).toEqual({ text: 'Compra → Mercado.', detail: ONLY_THIS });
    });

    it('só esta, trocando de categoria: a de antes e a de agora, como o back diz', () => {
      expect(outcomeNotice({ ...base, fromAccountId: 7, accountId: 6 }, 'Compra', label).text).toBe('Compra: Mercado → Hobbies › Futebol.');
    });

    it('só esta, marcada fora da rotina agora', () => {
      expect(outcomeNotice({ ...base, accountId: 7, extraordinary: true }, 'Compra', label).detail).toBe(`${ONLY_THIS} Fora da rotina.`);
    });

    it('só esta, sem categoria (só o nome ou a anotação): "Salvo."', () => {
      expect(outcomeNotice(base, 'Compra', label)).toEqual({ text: 'Salvo.', detail: ONLY_THIS });
    });

    it('regra do favorecido: o que aprendi e quantas a alteração mudou junto', () => {
      const r = rule({ amountMin: 55, amountMax: 55, counterAccountId: 6 });
      expect(outcomeNotice({ ...base, kind: 'RULE', accountId: 6, payeeName: 'Pessoa A', rule: r, along: 3 }, 'Pessoa A', label)).toEqual({
        text: 'Aprendi: as próximas de Pessoa A de R$ 55,00 são Hobbies › Futebol.',
        detail: 'Mudei também 3 transações junto.',
      });
    });

    it('regra por trecho do nome não fala do favorecido; o nome e o fora da rotina das próximas entram', () => {
      const r = rule({ payeeId: null, counterpartyOp: 'CONTAINS', counterpartyText: 'AURORA', amountMin: null, amountMax: null });
      expect(outcomeNotice({ ...base, kind: 'RULE', accountId: 7, title: 'Aurora', extraordinary: true, rule: r }, null, label).text).toBe(
        'Aprendi: as próximas com nome contém AURORA são Mercado, se chamam Aurora e ficam fora da rotina.',
      );
    });

    it('regra sem nada a ensinar: "Regra salva."', () => {
      expect(outcomeNotice({ ...base, kind: 'RULE', rule: rule() }, null, label)).toEqual({ text: 'Regra salva.', detail: '' });
    });

    it('sempre para o favorecido', () => {
      expect(outcomeNotice({ ...base, kind: 'PAYEE', accountId: 7, payeeName: 'Mercado Bom Preço', along: 1 }, 'X', label)).toEqual({
        text: 'Aprendi: as próximas de Mercado Bom Preço são Mercado.',
        detail: 'Mudei também 1 transação junto.',
      });
    });
  });
});
