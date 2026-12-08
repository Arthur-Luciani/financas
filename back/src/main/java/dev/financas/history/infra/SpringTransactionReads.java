package dev.financas.history.infra;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Supplier;

import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import dev.financas.history.application.TransactionReads;

/**
 * As leituras da transação do Spring (ADR-0053): presas a ela como um recurso, como a conexão, e soltas quando ela
 * termina (confirmada ou desfeita). Uma transação nova dentro de outra ({@code REQUIRES_NEW}) começa sem nada e, ao
 * terminar, devolve as leituras da de fora; uma gravação na de dentro esquece o tipo também na de fora, que vai ver o
 * que a de dentro confirmou. Sem transação de verdade na thread, toda leitura vai ao banco. O ponto de salvamento
 * ({@code NESTED}) não é usado no Cofre: as leituras dentro dele seguem a transação, mesmo se ele for desfeito.
 */
@Component
public class SpringTransactionReads implements TransactionReads {

	/** As leituras das transações suspensas na thread (as de fora de um {@code REQUIRES_NEW}), da mais recente. */
	private final ThreadLocal<Deque<Reads>> suspended = ThreadLocal.withInitial(ArrayDeque::new);

	@Override
	@SuppressWarnings("unchecked")
	public <T> T read(String kind, Object key, Supplier<T> loader) {
		Reads reads = current();
		if (reads == null) {
			return loader.get();
		}
		Map<Object, Object> ofKind = reads.byKind.get(kind);
		if (ofKind != null && ofKind.containsKey(key)) {
			return (T) ofKind.get(key);
		}
		// o loader pode ler outros tipos por aqui: o mapa só é mexido depois que ele volta
		T value = loader.get();
		reads.byKind.computeIfAbsent(kind, k -> new HashMap<>()).put(key, value);
		return value;
	}

	@Override
	@SuppressWarnings("unchecked")
	public <K, V> Map<K, V> readAll(String kind, Collection<K> keys, Function<List<K>, Map<K, V>> loader) {
		List<K> distinct = keys.stream().distinct().toList();
		Reads reads = current();
		Map<Object, Object> known = reads == null ? Map.of() : reads.byKind.getOrDefault(kind, Map.of());
		List<K> missing = distinct.stream().filter(key -> !known.containsKey(key)).toList();
		Set<K> toLoad = new HashSet<>(missing);
		Map<K, V> loaded = missing.isEmpty() ? Map.of() : loader.apply(missing);
		if (reads != null && !missing.isEmpty()) {
			// o loader pode ler outros tipos por aqui: o mapa só é mexido depois que ele volta
			Map<Object, Object> ofKind = reads.byKind.computeIfAbsent(kind, k -> new HashMap<>());
			for (K key : missing) {
				ofKind.put(key, loaded.get(key));
			}
		}
		Map<K, V> found = new LinkedHashMap<>();
		for (K key : distinct) {
			V value = toLoad.contains(key) ? loaded.get(key) : (V) known.get(key);
			if (value != null) {
				found.put(key, value);
			}
		}
		return found;
	}

	@Override
	public void wrote(String kind) {
		Reads reads = current();
		if (reads != null) {
			reads.byKind.remove(kind);
		}
		for (Reads outer : suspended.get()) {
			outer.byKind.remove(kind);
		}
	}

	@Override
	public void wrote(String kind, Collection<?> keys) {
		Reads reads = current();
		if (reads != null) {
			forget(reads, kind, keys);
		}
		for (Reads outer : suspended.get()) {
			forget(outer, kind, keys);
		}
	}

	private static void forget(Reads reads, String kind, Collection<?> keys) {
		Map<Object, Object> ofKind = reads.byKind.get(kind);
		if (ofKind != null) {
			keys.forEach(ofKind::remove);
		}
	}

	/** As leituras da transação aberta na thread; null sem transação de verdade. */
	private @Nullable Reads current() {
		if (!TransactionSynchronizationManager.isSynchronizationActive()
				|| !TransactionSynchronizationManager.isActualTransactionActive()) {
			return null;
		}
		Reads reads = (Reads) TransactionSynchronizationManager.getResource(this);
		if (reads == null) {
			reads = new Reads();
			TransactionSynchronizationManager.bindResource(this, reads);
			TransactionSynchronizationManager.registerSynchronization(new Release(reads));
		}
		return reads;
	}

	/** O que a transação leu, por tipo e por chave. */
	private static final class Reads {

		private final Map<String, Map<Object, Object>> byKind = new HashMap<>();

	}

	/** Solta as leituras quando a transação é suspensa ou termina, e as devolve quando ela volta. */
	private final class Release implements TransactionSynchronization {

		private final Reads reads;

		private Release(Reads reads) {
			this.reads = reads;
		}

		@Override
		public void suspend() {
			TransactionSynchronizationManager.unbindResourceIfPossible(SpringTransactionReads.this);
			suspended.get().push(reads);
		}

		@Override
		public void resume() {
			suspended.get().remove(reads);
			TransactionSynchronizationManager.bindResource(SpringTransactionReads.this, reads);
		}

		@Override
		public void afterCompletion(int status) {
			TransactionSynchronizationManager.unbindResourceIfPossible(SpringTransactionReads.this);
		}

	}

}
