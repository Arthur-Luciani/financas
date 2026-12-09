package dev.financas.history.application;

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.function.Supplier;

/**
 * O que uma transação do banco já leu (ADR-0053): um repositório pede a leitura por {@link #read}, e, na mesma
 * transação, a mesma leitura (o mesmo tipo e a mesma chave) devolve o que a primeira trouxe, sem ir ao banco de novo.
 * Toda gravação de um tipo esquece o que se leu dele ({@link #wrote}). Fora de uma transação, e depois que ela
 * termina, nada se guarda: não é cache entre requisições.
 *
 * <p>
 * Só se guarda o que é imutável (as entidades do domínio são). O repositório que lê por aqui é o único que grava o
 * tipo, e chama {@link #wrote} em toda gravação, antes de ela ir ao banco.
 */
public interface TransactionReads {

	/**
	 * O tipo das linhas que somem junto com a transação do livro apagada (a FK em cascata do banco, que não passa por
	 * repositório nenhum), pela chave do id da transação ({@code Long}). Quem lê uma dessas tabelas pela peça usa este
	 * tipo, e quem apaga transações chama {@link #wrote(String, Collection)} com ele e os ids apagados (#565, etapa 8).
	 */
	String GONE_WITH_TRANSACTION = "gone-with-transaction";

	/** Sem transação, sem memória: toda leitura vai ao banco (os testes de repositório sem Spring). */
	TransactionReads NONE = new TransactionReads() {

		@Override
		public <T> T read(String kind, Object key, Supplier<T> loader) {
			return loader.get();
		}

		@Override
		public <K, V> Map<K, V> readAll(String kind, Collection<K> keys, Function<List<K>, Map<K, V>> loader) {
			List<K> distinct = keys.stream().distinct().toList();
			Map<K, V> loaded = distinct.isEmpty() ? Map.of() : loader.apply(distinct);
			Map<K, V> found = new LinkedHashMap<>();
			for (K key : distinct) {
				V value = loaded.get(key);
				if (value != null) {
					found.put(key, value);
				}
			}
			return found;
		}

		@Override
		public void wrote(String kind) {
			// nada guardado, nada a esquecer
		}

		@Override
		public void wrote(String kind, Collection<?> keys) {
			// nada guardado, nada a esquecer
		}

	};

	/**
	 * O que a leitura {@code key} do tipo {@code kind} trouxe nesta transação, ou o que {@code loader} trouxer agora
	 * (e fica guardado até o fim dela ou até uma gravação do tipo). {@code key} tem {@code equals} e
	 * {@code hashCode} de valor.
	 */
	<T> T read(String kind, Object key, Supplier<T> loader);

	/**
	 * As leituras {@code keys} do tipo {@code kind} de uma vez: as que esta transação já fez saem dela, e as outras
	 * vêm numa chamada só de {@code loader}, que devolve o que achou por chave (a chave que ele não devolve fica
	 * guardada como não achada). O resultado tem só as achadas, na ordem das chaves. Uma chave lida por aqui não se
	 * lê por {@link #read}, e vice-versa: os dois guardam valores de forma diferente.
	 */
	<K, V> Map<K, V> readAll(String kind, Collection<K> keys, Function<List<K>, Map<K, V>> loader);

	/** O tipo {@code kind} foi (ou vai ser) gravado: o que se leu dele nesta transação é esquecido. */
	void wrote(String kind);

	/**
	 * Só as leituras {@code keys} do tipo {@code kind} foram (ou vão ser) gravadas: elas são esquecidas, e as outras
	 * leituras do tipo ficam. Para o tipo lido por chave ({@link #readAll}) cuja gravação sabe as chaves que muda; o que
	 * depende de outras chaves (uma consulta, uma soma) fica num tipo à parte, esquecido inteiro por {@link #wrote(String)}.
	 */
	void wrote(String kind, Collection<?> keys);

}
