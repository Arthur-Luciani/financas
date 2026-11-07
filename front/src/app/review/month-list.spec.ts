import { transaction } from '../api/testing';
import { ReviewedItem } from '../api/types';
import { howText, nextPending } from './month-list';

function pending(id: number, date: string) {
  return { transaction: transaction({ id, date }) };
}

function reviewed(how: string, along: ReviewedItem['along'] = null, date = '2026-08-10'): ReviewedItem {
  return { transaction: transaction({ id: 50, date }), name: 'Compra', nameSource: 'MANUAL', payeeName: 'Primor', how, along };
}

describe('a lista do mês na revisão', () => {
  const list = [pending(3, '2026-08-02'), pending(4, '2026-08-05'), pending(7, '2026-08-05'), pending(9, '2026-08-20')];

  it('a próxima pendente é a que vem depois da atual, pela data', () => {
    expect(nextPending(list, transaction({ id: 4, date: '2026-08-05' }))).toBe(7);
  });

  it('a atual pode já ter saído da lista: vale a data dela', () => {
    expect(nextPending(list, transaction({ id: 5, date: '2026-08-10' }))).toBe(9);
  });

  it('depois da última, dá a volta', () => {
    expect(nextPending(list, transaction({ id: 9, date: '2026-08-20' }))).toBe(3);
  });

  it('sem atual, a primeira; sem pendentes, nenhuma', () => {
    expect(nextPending(list, null)).toBe(3);
    expect(nextPending([], transaction({ id: 1 }))).toBeNull();
  });

  it('com só a atual na lista, ela mesma', () => {
    expect(nextPending([pending(3, '2026-08-02')], transaction({ id: 3, date: '2026-08-02' }))).toBe(3);
  });

  it('o como de cada revisada', () => {
    expect(howText(reviewed('ONLY_THIS'))).toBe('só esta');
    expect(howText(reviewed('PAYEE'))).toBe('sempre para Primor');
    expect(howText(reviewed('RULE'))).toBe('por uma regra');
    expect(howText({ ...reviewed('PAYEE'), payeeName: null })).toBe('sempre para Compra');
    expect(howText(reviewed('ALONG', { id: 1, name: 'Mercado do mês', date: '2026-08-03' }))).toBe('saiu junto com a de Mercado do mês');
  });

  it('sem a escolhida (juntada a outra), diz só que saiu junto', () => {
    expect(howText(reviewed('ALONG'))).toBe('saiu junto com outra');
  });

  it('a escolhida de outro mês leva a data', () => {
    expect(howText(reviewed('ALONG', { id: 1, name: 'Mercado do mês', date: '2026-09-03' }))).toBe(
      'saiu junto com a de Mercado do mês, de 03/09',
    );
  });
});
