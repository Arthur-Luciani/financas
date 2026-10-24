import { ReviewGuess } from '../api/types';

/**
 * O motivo do palpite da revisão (#262), em uma frase, na redação do desenho (#280): o back manda os números
 * (`ReviewItem.guesses`) e a tela escreve.
 *
 * @param payee    o favorecido desta transação, como a revisão o mostra
 * @param category o caminho da categoria do palpite ("Saúde › Farmácia")
 */
export function guessReason(guess: ReviewGuess, payee: string, category: string): string {
  if (guess.basis === 'SIMILAR') {
    const others = guess.count - guess.examples.length;
    const names =
      others > 0
        ? `${guess.examples.join(', ')} e mais ${others}`
        : guess.examples.length > 1
          ? `${guess.examples.slice(0, -1).join(', ')} e ${guess.examples.at(-1)}`
          : (guess.examples[0] ?? '');
    return guess.count > 1
      ? `Outros ${guess.count} favorecidos de nome parecido (${names}) estão em ${category}.`
      : `Outro favorecido de nome parecido (${names}) está em ${category}.`;
  }
  if (guess.total === 1) {
    return `A última de ${payee} foi ${category}.`;
  }
  if (guess.count === guess.total) {
    return `As ${guess.total} últimas de ${payee} foram ${category}.`;
  }
  return `${guess.count} das ${guess.total} de ${payee} ${guess.count > 1 ? 'foram' : 'foi'} ${category}.`;
}
