import { CORRENTE, FUTEBOL, PROPRIAS, SALDO_INICIAL, counter, fact, transaction } from '../api/testing';
import {
  amountOf,
  centsSum,
  channelLabel,
  counterAccountId,
  facts,
  isJoined,
  isOpening,
  mainNature,
  natureLabel,
  natureTone,
  statusPending,
} from './transactions';

describe('lançamentos de fato e contrapartida', () => {
  it('a categoria é a contrapartida; em "A classificar" não há categoria', () => {
    expect(counterAccountId(transaction())).toBeNull();
    expect(counterAccountId(transaction({ pending: false, entries: [fact(), counter(FUTEBOL.id)] }))).toBe(FUTEBOL.id);
  });

  it('a transferência para conta sua tem a conta como contrapartida', () => {
    const t = transaction({ pending: false, entries: [fact({ amount: -500 }), counter(PROPRIAS.id, 500)] });

    expect(counterAccountId(t)).toBe(PROPRIAS.id);
  });

  it('juntada = mais de um fato, e aí não há contrapartida única', () => {
    const reversal = transaction({
      pending: false,
      entries: [fact({ id: 100, amount: -22.57 }), fact({ id: 102, amount: 22.57, postedOn: '2026-08-07', channel: 'REVERSAL' })],
    });

    expect(isJoined(reversal)).toBe(true);
    expect(facts(reversal).map((e) => e.id)).toEqual([100, 102]);
    expect(counterAccountId(reversal)).toBeNull();
    expect(isJoined(transaction())).toBe(false);
  });

  it('dividida (duas contrapartidas) também não tem categoria única', () => {
    const split = transaction({ pending: false, entries: [fact({ amount: -100 }), counter(FUTEBOL.id, 60), counter(10, 40, { id: 103 })] });

    expect(counterAccountId(split)).toBeNull();
  });

  it('saldo de abertura não se corrige à mão', () => {
    const opening = transaction({ entries: [fact({ amount: 1234.56, channel: null }), counter(SALDO_INICIAL.id, -1234.56)] });

    expect(isOpening(opening)).toBe(true);
    expect(isOpening(transaction())).toBe(false);
  });
});

describe('pendente de status', () => {
  it('algum fato ainda pendente na fonte; o removido não conta', () => {
    expect(statusPending(transaction({ entries: [fact({ status: 'PENDING' }), counter()] }))).toBe(true);
    expect(statusPending(transaction())).toBe(false);
    expect(statusPending(transaction({ entries: [fact({ status: 'REMOVED' }), counter()] }))).toBe(false);
  });
});

describe('valor na lista', () => {
  it('o valor do primeiro fato, no sinal da conta (saída negativa)', () => {
    expect(amountOf(transaction())).toBe(-60);
  });

  it('na transferência juntada, a perna que sai', () => {
    const t = transaction({ entries: [fact({ amount: -500 }), fact({ id: 102, accountId: 7, amount: 500 })] });

    expect(amountOf(t)).toBe(-500);
  });

  it('soma em centavos, sem erro de ponto flutuante', () => {
    expect(centsSum([0.1, 0.2])).toBe(0.3);
    expect(centsSum([87.4, -22.57, 22.57])).toBe(87.4);
    expect(centsSum([])).toBe(0);
  });
});

describe('natureza e meio', () => {
  it('a natureza principal é a de maior valor', () => {
    const t = transaction({
      natures: [
        { nature: 'REFUND', amount: 10 },
        { nature: 'EXPENSE', amount: 50 },
      ],
    });

    expect(mainNature(t)).toBe('EXPENSE');
    expect(mainNature(transaction({ natures: [] }))).toBe('PENDING');
  });

  it('rótulos em português', () => {
    expect(natureLabel('EXPENSE')).toBe('Gasto');
    expect(natureLabel('INCOME')).toBe('Receita');
    expect(natureLabel('TRANSFER')).toBe('Transferência');
    expect(natureLabel('DEBT_PAYMENT')).toBe('Pagamento de fatura');
    expect(natureLabel('REFUND')).toBe('Reembolso');
    expect(natureLabel('REVERSAL')).toBe('Estorno');
    expect(natureLabel('ADJUSTMENT')).toBe('Ajuste');
    expect(natureLabel('PENDING')).toBe('Sem categoria');
    expect(channelLabel('PIX')).toBe('Pix');
    expect(channelLabel('DEBIT')).toBe('Débito');
    expect(channelLabel('YIELD')).toBe('Rendimento');
    expect(channelLabel('REVERSAL')).toBe('Estorno');
    expect(channelLabel(null)).toBe('');
  });

  it('tom da etiqueta: pendente em destaque, fora do gasto neutro', () => {
    expect(natureTone('PENDING')).toBe('pending');
    expect(natureTone('EXPENSE')).toBe('category');
    expect(natureTone('INCOME')).toBe('ok');
    expect(natureTone('TRANSFER')).toBe('neutral');
  });

  it('fato da corrente vem primeiro', () => {
    expect(facts(transaction())[0].accountId).toBe(CORRENTE.id);
  });
});
