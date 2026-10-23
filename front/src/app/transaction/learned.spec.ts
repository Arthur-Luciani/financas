import { CorrectionRule, Learned, Rule } from '../api/types';
import {
  GENERIC_ONLY_THIS,
  ONLY_THIS,
  alsoChanged,
  learnedSentence,
  lesson,
  lessonResult,
  reviewNotice,
  ruleLesson,
  saveNotice,
} from './learned';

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

  it('o que mudou além desta', () => {
    expect(alsoChanged(0)).toBe('');
    expect(alsoChanged(1)).toBe('Mudei também 1 que já estava aqui.');
    expect(alsoChanged(3)).toBe('Mudei também 3 que já estavam aqui.');
  });

  it('só desta vez, e o porquê do nome genérico', () => {
    expect(ONLY_THIS).toBe('Só desta vez: na próxima eu pergunto de novo.');
    expect(GENERIC_ONLY_THIS).toBe('Só desta vez: como é uma pessoa ou um nome genérico, na próxima eu pergunto de novo.');
  });

  describe('o aviso depois de salvar na sidebar', () => {
    const byPayee: CorrectionRule = {
      byPayee: true,
      counterpartyOp: null,
      counterpartyText: null,
      descriptionOp: null,
      descriptionText: null,
      channels: null,
      amountMin: 55,
      amountMax: 55,
      dayMin: null,
      dayMax: null,
      sameAccount: false,
      document: null,
    };

    it('sempre para um favorecido genérico: só desta vez, com o motivo', () => {
      const plan = { kind: 'only' as const, correction: { scope: 'ONLY_THIS' as const, accountId: 7 }, note: null, generic: true };
      expect(saveNotice(plan, 'PIX Marketplace', 'PIX MARKETPLACE', 'Mercado', 0)).toEqual({ text: 'Feito.', detail: GENERIC_ONLY_THIS });
    });

    it('regra: o que aprendi e quantas mudei além desta', () => {
      const plan = { kind: 'rule' as const, correction: { scope: 'RULE' as const, accountId: 6, title: '', rule: byPayee }, note: null };
      expect(saveNotice(plan, 'Pessoa A', 'PIX PESSOA A', 'Hobbies › Futebol', 3)).toEqual({
        text: 'Aprendi: as próximas de Pessoa A de R$ 55,00 são Hobbies › Futebol.',
        detail: 'Mudei também 3 que já estavam aqui.',
      });
    });

    it('regra por trecho do nome não fala do favorecido', () => {
      const rule = {
        ...byPayee,
        byPayee: false,
        counterpartyOp: 'CONTAINS' as const,
        counterpartyText: 'AURORA',
        amountMin: null,
        amountMax: null,
      };
      const plan = { kind: 'rule' as const, correction: { scope: 'RULE' as const, accountId: 6, title: 'Aurora', rule }, note: null };
      expect(saveNotice(plan, 'Aurora Ltda', 'AURORA LTDA', 'Mercado', 0)).toEqual({
        text: 'Aprendi: as próximas com nome contém AURORA são Mercado e se chamam Aurora.',
        detail: '',
      });
    });

    it('categoria padrão do favorecido', () => {
      const plan = { kind: 'payee' as const, correction: { scope: 'PAYEE' as const, accountId: 7 }, note: null };
      expect(saveNotice(plan, 'Mercado Bom Preço', 'MERCADO BOM PRECO', 'Mercado', 1)).toEqual({
        text: 'Aprendi: as próximas de Mercado Bom Preço são Mercado.',
        detail: 'Mudei também 1 que já estava aqui.',
      });
    });

    it('sem categoria nem nome não aprendeu nada: só "Salvo."', () => {
      const plan = { kind: 'payee' as const, correction: { scope: 'PAYEE' as const }, note: 'racha de sábado' };
      expect(saveNotice(plan, 'Pessoa A', 'PIX PESSOA A', null, 0)).toEqual({ text: 'Salvo.', detail: '' });
    });

    it('nome apagado em "Sempre para": as próximas ficam com o nome informado', () => {
      const plan = { kind: 'payee' as const, correction: { scope: 'PAYEE' as const, title: '' }, note: null };
      expect(saveNotice(plan, 'Padaria do Zé', 'PAG*JOSE', null, 2)).toEqual({
        text: 'Aprendi: as próximas de Padaria do Zé se chamam PAG*JOSE.',
        detail: 'Mudei também 2 que já estavam aqui.',
      });
      const withCategory = { ...plan, correction: { ...plan.correction, accountId: 7 } };
      expect(saveNotice(withCategory, 'Padaria do Zé', 'PAG*JOSE', 'Mercado', 0).text).toBe(
        'Aprendi: as próximas de Padaria do Zé são Mercado e se chamam PAG*JOSE.',
      );
    });

    it('nome apagado em "Sempre para" de quem não tinha nome dado: nada a aprender sobre o nome', () => {
      const plan = { kind: 'payee' as const, correction: { scope: 'PAYEE' as const, title: '' }, note: null };
      expect(saveNotice(plan, 'PAG*JOSE', 'PAG*JOSE', null, 0)).toEqual({ text: 'Salvo.', detail: '' });
      const withCategory = { ...plan, correction: { ...plan.correction, accountId: 7 } };
      expect(saveNotice(withCategory, 'PAG*JOSE', 'PAG*JOSE', 'Mercado', 0).text).toBe('Aprendi: as próximas de PAG*JOSE são Mercado.');
    });

    it('só esta', () => {
      const plan = { kind: 'only' as const, correction: { scope: 'ONLY_THIS' as const, accountId: 7 }, note: null };
      expect(saveNotice(plan, 'Pessoa A', 'PIX PESSOA A', 'Mercado', 0)).toEqual({ text: 'Feito.', detail: ONLY_THIS });
    });
  });

  describe('o aviso depois de responder na Revisar', () => {
    const base = {
      payee: 'Pessoa A',
      name: 'Pessoa A',
      account: 'Hobbies › Futebol',
      title: null,
      amount: 55,
      reported: 'PIX PESSOA A',
      generic: false,
      extraordinary: false,
      others: 0,
    };

    it('lembrar para o favorecido', () => {
      expect(reviewNotice({ ...base, scope: 'PAYEE', others: 2 })).toEqual({
        title: 'Aprendi: as próximas de Pessoa A são Hobbies › Futebol.',
        detail: 'Mudei também 2 que já estavam aqui.',
      });
    });

    it('lembrar para o favorecido com fora da rotina: o fora da rotina é só desta', () => {
      expect(reviewNotice({ ...base, scope: 'PAYEE', extraordinary: true, others: 2 })).toEqual({
        title: 'Aprendi: as próximas de Pessoa A são Hobbies › Futebol.',
        detail: 'Fora da rotina só esta. Mudei também 2 que já estavam aqui.',
      });
      expect(reviewNotice({ ...base, scope: 'PAYEE', extraordinary: true }).detail).toBe('Fora da rotina só esta.');
    });

    it('nome apagado ao lembrar para o favorecido: as próximas ficam com o nome informado', () => {
      expect(reviewNotice({ ...base, payee: 'Padaria do Zé', scope: 'PAYEE', title: '', reported: 'PAG*JOSE' })).toEqual({
        title: 'Aprendi: as próximas de Padaria do Zé são Hobbies › Futebol e se chamam PAG*JOSE.',
        detail: '',
      });
    });

    it('nome apagado de quem não tinha nome dado: nada muda no aviso', () => {
      expect(reviewNotice({ ...base, payee: 'PAG*JOSE', scope: 'PAYEE', title: '', reported: 'PAG*JOSE' }).title).toBe(
        'Aprendi: as próximas de PAG*JOSE são Hobbies › Futebol.',
      );
    });

    it('nome apagado só conta para o favorecido, e sem nome informado não há o que citar', () => {
      expect(reviewNotice({ ...base, scope: 'AMOUNT', title: '', reported: 'PAG*JOSE' }).title).toBe(
        'Aprendi: as próximas de Pessoa A de R$ 55,00 são Hobbies › Futebol.',
      );
      expect(reviewNotice({ ...base, scope: 'PAYEE', title: '', reported: null }).title).toBe(
        'Aprendi: as próximas de Pessoa A são Hobbies › Futebol.',
      );
    });

    it('lembrar pelo valor com fora da rotina: a regra lembra, e o aviso diz', () => {
      expect(reviewNotice({ ...base, scope: 'AMOUNT', extraordinary: true })).toEqual({
        title: 'Aprendi: as próximas de Pessoa A de R$ 55,00 são Hobbies › Futebol e ficam fora da rotina.',
        detail: '',
      });
    });

    it('lembrar pelo valor, com o nome', () => {
      expect(reviewNotice({ ...base, scope: 'AMOUNT', title: 'Futebol' })).toEqual({
        title: 'Aprendi: as próximas de Pessoa A de R$ 55,00 são Hobbies › Futebol e se chamam Futebol.',
        detail: '',
      });
    });

    it('só esta, e o porquê do nome genérico', () => {
      expect(reviewNotice({ ...base, scope: 'ONLY_THIS' })).toEqual({ title: 'Pessoa A → Hobbies › Futebol.', detail: ONLY_THIS });
      expect(reviewNotice({ ...base, scope: 'ONLY_THIS', name: 'PIX MARKETPLACE', account: 'Compras', generic: true })).toEqual({
        title: 'PIX MARKETPLACE → Compras.',
        detail: GENERIC_ONLY_THIS,
      });
    });
  });
});
