package dev.financas.history.application;

import java.util.List;
import java.util.Optional;

/**
 * Um tipo de agregado que o histórico acompanha (ADR-0016). Cada contexto implementa o seu (o
 * Livro: transação e conta; a Classificação: favorecido e regra) e o histórico não conhece nenhum.
 *
 * O estado é o agregado inteiro, comparado por {@code equals}: a fotografia ida e volta tem de
 * devolver um estado igual.
 *
 * @param <T> o agregado (um record do domínio)
 */
public interface TrackedAggregate<T> {

	/** O nome do tipo no histórico, como {@code "transaction"}. Nunca muda depois de gravado. */
	String type();

	/** O estado atual; vazio se o agregado não existe. */
	Optional<T> find(long id);

	/**
	 * Deixa os agregados como os estados dados (recriando com o mesmo id o que não existe) e apaga os
	 * de {@code removedIds}, de uma vez: entre um e outro o conjunto pode não estar coerente.
	 *
	 * @throws IllegalStateException se o estado não pode voltar (um nome que outra conta tomou, uma
	 *                               conta que já tem lançamentos)
	 */
	void restore(List<T> states, List<Long> removedIds);

	/** A fotografia do estado, em JSON. */
	String toSnapshot(T state);

	T fromSnapshot(String snapshot);
}
