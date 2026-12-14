package dev.financas.classification.web.correction;

import java.util.List;

import dev.financas.classification.domain.guess.CategoryGuesses;

/**
 * Um palpite de categoria, com o motivo em números (a tela escreve a frase): o da revisão e o da folha de correção.
 *
 * @param basis    {@code PAYEE} (para onde foram as do favorecido), {@code ACTIVITY} (favorecidos do mesmo ramo) ou
 *                 {@code SIMILAR} (favorecidos de nome parecido)
 * @param count    {@code PAYEE}: quantas do favorecido foram para a conta; {@code ACTIVITY} e {@code SIMILAR}: quantos
 *                 favorecidos do mesmo ramo (ou parecidos) estão nela
 * @param total    {@code PAYEE}: quantas do favorecido já foram classificadas; {@code ACTIVITY} e {@code SIMILAR}:
 *                 quantos favorecidos votaram
 * @param examples {@code ACTIVITY} e {@code SIMILAR}: até dois nomes dos que estão na conta
 */
record Guess(long accountId, String basis, int count, int total, List<String> examples) {

	static Guess of(CategoryGuesses.Guess guess) {
		return new Guess(guess.accountId(), guess.basis().name(), guess.count(), guess.total(), guess.examples());
	}

	static List<Guess> of(List<CategoryGuesses.Guess> guesses) {
		return guesses.stream().map(Guess::of).toList();
	}
}
