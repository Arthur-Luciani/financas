import { describe, expect, it } from 'vitest';

import { ReviewGuess } from '../api/types';
import { guessReason } from './guess';

describe('o motivo do palpite (#262)', () => {
  const payee = (count: number, total: number): ReviewGuess => ({ accountId: 1, basis: 'PAYEE', count, total, examples: [] });
  const similar = (count: number, examples: string[]): ReviewGuess => ({
    accountId: 1,
    basis: 'SIMILAR',
    count,
    total: count + 1,
    examples,
  });

  it('pelo favorecido: todas, a única ou parte delas', () => {
    expect(guessReason(payee(3, 3), 'Padaria Sol', 'Mercado')).toBe('As 3 últimas de Padaria Sol foram Mercado.');
    expect(guessReason(payee(1, 1), 'Padaria Sol', 'Mercado')).toBe('A última de Padaria Sol foi Mercado.');
    expect(guessReason(payee(4, 5), 'Pessoa B', 'Pessoas')).toBe('4 das 5 de Pessoa B foram Pessoas.');
    expect(guessReason(payee(1, 5), 'Pessoa B', 'Mercado')).toBe('1 das 5 de Pessoa B foi Mercado.');
  });

  it('por nome parecido: um, dois ou mais favorecidos', () => {
    expect(guessReason(similar(1, ['Drogaria Sol']), 'Farmácia São João', 'Saúde › Farmácia')).toBe(
      'Outro favorecido de nome parecido (Drogaria Sol) está em Saúde › Farmácia.',
    );
    expect(guessReason(similar(2, ['Farmácia A', 'Farmácia B']), 'X', 'Saúde')).toBe(
      'Outros 2 favorecidos de nome parecido (Farmácia A e Farmácia B) estão em Saúde.',
    );
    expect(guessReason(similar(4, ['Farmácia A', 'Farmácia B']), 'X', 'Saúde')).toBe(
      'Outros 4 favorecidos de nome parecido (Farmácia A, Farmácia B e mais 2) estão em Saúde.',
    );
  });

  it('pelo mesmo ramo: um ou mais favorecidos', () => {
    const activity = (count: number, examples: string[]): ReviewGuess => ({
      accountId: 1,
      basis: 'ACTIVITY',
      count,
      total: count,
      examples,
    });
    expect(guessReason(activity(1, ['Lanchonete Um']), 'Café Novo', 'Alimentação')).toBe(
      'Outro favorecido do mesmo ramo (Lanchonete Um) está em Alimentação.',
    );
    expect(guessReason(activity(3, ['Bar Dois', 'Lanche Um']), 'Café Novo', 'Alimentação')).toBe(
      'Outros 3 favorecidos do mesmo ramo (Bar Dois, Lanche Um e mais 1) estão em Alimentação.',
    );
  });
});
