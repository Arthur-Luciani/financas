import { fact, transaction } from '../api/testing';
import { JoinSuggestion } from '../api/types';
import { joinQuestion, suggestionsIn } from './join';

function suggestion(kind: JoinSuggestion['kind'], firstDate = '2026-08-05', secondDate = '2026-08-06'): JoinSuggestion {
  return {
    signature: kind + firstDate,
    kind,
    first: transaction({ id: 1, date: firstDate, entries: [fact({ amount: -500 })] }),
    firstName: 'Conta Origem',
    second: transaction({ id: 2, date: secondDate, entries: [fact({ id: 102, accountId: 7, amount: 500 })] }),
    secondName: 'Conta Destino',
  };
}

describe('sugestão de junção', () => {
  it('a pergunta de cada tipo', () => {
    expect(joinQuestion('TRANSFER')).toBe('É o mesmo dinheiro indo de uma conta sua para outra?');
    expect(joinQuestion('ARRIVED')).toBe('É a transferência que você já marcou, chegando na outra conta?');
    expect(joinQuestion('REVERSAL')).toBe('É uma devolução: o dinheiro saiu e voltou?');
  });

  it('as do mês: alguma das duas transações no mês', () => {
    const list = [
      suggestion('TRANSFER'),
      suggestion('REVERSAL', '2026-07-30', '2026-08-02'),
      suggestion('ARRIVED', '2026-06-01', '2026-06-02'),
    ];

    expect(suggestionsIn(list, '2026-08').map((s) => s.kind)).toEqual(['TRANSFER', 'REVERSAL']);
    expect(suggestionsIn(list, null)).toHaveLength(3);
  });
});
