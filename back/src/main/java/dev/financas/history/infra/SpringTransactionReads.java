package dev.financas.history.infra;

import java.util.HashMap;
import java.util.Map;
import java.util.function.Supplier;

import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import dev.financas.history.application.TransactionReads;

/**
 * As leituras da transação do Spring (ADR-0053): presas a ela como um recurso, como a conexão, e soltas quando ela
 * termina (confirmada ou desfeita). Uma transação nova dentro de outra ({@code REQUIRES_NEW}) começa sem nada e, ao
 * terminar, devolve as leituras da de fora. Sem transação de verdade na thread, toda leitura vai ao banco.
 */
@Component
public class SpringTransactionReads implements TransactionReads {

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
	public void wrote(String kind) {
		Reads reads = current();
		if (reads != null) {
			reads.byKind.remove(kind);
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
		}

		@Override
		public void resume() {
			TransactionSynchronizationManager.bindResource(SpringTransactionReads.this, reads);
		}

		@Override
		public void afterCompletion(int status) {
			TransactionSynchronizationManager.unbindResourceIfPossible(SpringTransactionReads.this);
		}

	}

}
