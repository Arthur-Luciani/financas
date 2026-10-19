package dev.financas.history.application;

import java.util.Objects;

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

	/**
	 * O estado com o que não é decisão (os fatos, que só a fonte muda, ADR-0014) como em
	 * {@code reference}, ou como está agora se ela não o tem. O desfazer compara e restaura por aqui:
	 * leva de volta as decisões e deixa as revisões da fonte. O padrão é o próprio estado (tudo é
	 * decisão).
	 *
	 * @param reference o outro estado do mesmo agregado; nulo se ele não existe
	 */
	default T withFactsOf(T state, T reference) {
		return state;
	}

	/**
	 * Os dois estados são o mesmo, para decidir se o desfazer tem conflito? O padrão é a igualdade; um
	 * agregado cujo reconstruir a partir das revisões da fonte perde detalhes sem importância (como o id
	 * de uma contrapartida recriada) os ignora aqui.
	 */
	default boolean sameState(T a, T b) {
		return Objects.equals(a, b);
	}

	/** A fotografia do estado, em JSON. */
	String toSnapshot(T state);

	T fromSnapshot(String snapshot);
}
