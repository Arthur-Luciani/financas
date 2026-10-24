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
    expect(guessReason(payee(3, 3), 'Padaria Sol', 'Mercado')).toBe('As 3 de Padaria Sol foram para Mercado.');
    expect(guessReason(payee(1, 1), 'Padaria Sol', 'Mercado')).toBe('A última de Padaria Sol foi para Mercado.');
    expect(guessReason(payee(4, 5), 'Pessoa B', 'Pessoas')).toBe('4 das 5 de Pessoa B foram para Pessoas.');
    expect(guessReason(payee(1, 5), 'Pessoa B', 'Mercado')).toBe('1 das 5 de Pessoa B foi para Mercado.');
  });

  it('por nome parecido: um, dois ou mais favorecidos', () => {
    expect(guessReason(similar(1, ['Drogaria Sol']), 'Farmácia São João', 'Saúde › Farmácia')).toBe(
      'Drogaria Sol, de nome parecido, está em Saúde › Farmácia.',
    );
    expect(guessReason(similar(2, ['Farmácia A', 'Farmácia B']), 'X', 'Saúde')).toBe(
      'Farmácia A e Farmácia B, de nome parecido, estão em Saúde.',
    );
    expect(guessReason(similar(4, ['Farmácia A', 'Farmácia B']), 'X', 'Saúde')).toBe(
      'Farmácia A, Farmácia B e mais 2, de nome parecido, estão em Saúde.',
    );
  });
});
