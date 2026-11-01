package dev.financas.history.application;

import java.time.Clock;
import java.util.List;
import java.util.Objects;
import java.util.function.Supplier;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import dev.financas.history.domain.AggregateChange;
import dev.financas.history.domain.AggregateKey;
import dev.financas.history.domain.ChangeCause;
import dev.financas.history.domain.OpenBatch;

/**
 * O registrador de mudanças (ADR-0010, ADR-0016). Os casos de uso que mudam decisões abrem um lote
 * com {@link #within}; os repositórios que eles recebem anotam aqui o antes e o depois de cada
 * agregado ({@link #changed}); ao fim, o lote é gravado no {@link ChangeHistory}, na mesma
 * transação de banco do caso de uso.
 *
 * <ul>
 * <li>Um lote dentro de outro entra no de fora.</li>
 * <li>As regras de acúmulo são do {@link OpenBatch}; lote sem mudança não é gravado.</li>
 * <li>Mudar algo fora de um lote é erro: nenhum caminho escapa do histórico.</li>
 * <li>Antes de gravar o lote de fora, os {@link BatchClosing} agem sobre ele, e o que eles gravam
 * entra no lote.</li>
 * <li>Depois de gravado o lote de fora, os {@link BatchRecorded} são avisados, depois do commit (ADR-0043).</li>
 * </ul>
 */
@Component
public class ChangeRecorder {

	private static final Logger log = LoggerFactory.getLogger(ChangeRecorder.class);

	private final ChangeHistory history;

	private final Clock clock;

	/** Pelo provedor: quem fecha o lote usa repositórios que dependem deste registrador. */
	private final ObjectProvider<BatchClosing> closings;

	private final ObjectProvider<BatchRecorded> listeners;

	// Por instância, não static: cada contexto do Spring (os testes sobem vários na mesma JVM) tem o seu.
	@SuppressWarnings("ThreadLocalUsage")
	private final ThreadLocal<OpenBatch> current = new ThreadLocal<>();

	/** O lote gravado pela última ação desta thread (para a resposta oferecer "Desfazer"). */
	@SuppressWarnings("ThreadLocalUsage")
	private final ThreadLocal<Long> lastBatchId = new ThreadLocal<>();

	public ChangeRecorder(ChangeHistory history, Clock clock, ObjectProvider<BatchClosing> closings,
			ObjectProvider<BatchRecorded> listeners) {
		this.history = history;
		this.clock = clock;
		this.closings = closings;
		this.listeners = listeners;
	}

	/** Roda {@code work} dentro de um lote (ou do lote já aberto) e grava o lote ao fim. */
	public <T> T within(ChangeCause cause, Supplier<T> work) {
		boolean outermost = current.get() == null;
		if (outermost) {
			current.set(OpenBatch.of(cause));
			lastBatchId.remove();
		}
		try {
			T result = work.get();
			if (outermost) {
				if (!current.get().isEmpty()) {
					closings.orderedStream().forEach(closing -> closing.closing(current.get()));
				}
				OpenBatch batch = current.get();
				if (!batch.isEmpty()) {
					lastBatchId.set(history.save(clock.instant(), batch));
					notifyAfterCommit(batch);
				}
			}
			return result;
		}
		finally {
			if (outermost) {
				current.remove();
			}
		}
	}

	private void notifyAfterCommit(OpenBatch batch) {
		if (TransactionSynchronizationManager.isSynchronizationActive()) {
			TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
				@Override
				public void afterCommit() {
					notifyListeners(batch.cause(), batch.changes());
				}
			});
		}
		else {
			notifyListeners(batch.cause(), batch.changes());
		}
	}

	private void notifyListeners(ChangeCause cause, List<AggregateChange> changes) {
		listeners.orderedStream().forEach(listener -> {
			try {
				listener.recorded(cause, changes);
			}
			catch (RuntimeException e) {
				log.warn("O aviso de lote gravado falhou: {}", e.getMessage());
			}
		});
	}

	/** Como {@link #within}, devolvendo também o lote gravado (para a resposta oferecer "Desfazer"). */
	public <T> Recorded<T> recorded(ChangeCause cause, Supplier<T> work) {
		T value = within(cause, work);
		return new Recorded<>(value, lastBatchId());
	}

	public void within(ChangeCause cause, Runnable work) {
		within(cause, () -> {
			work.run();
			return null;
		});
	}

	/** O id do lote gravado pela última ação desta thread; nulo se ela não mudou nada. */
	public Long lastBatchId() {
		return lastBatchId.get();
	}

	/** O texto do lote aberto para a tela; a última descrição vale. */
	public void describe(String summary) {
		OpenBatch open = current.get();
		if (open != null) {
			current.set(open.describe(summary));
		}
	}

	/**
	 * Anota que o agregado passou de {@code before} a {@code after} (nulo antes = criado; nulo
	 * depois = apagado).
	 *
	 * @throws IllegalStateException se algo mudou fora de um lote
	 */
	public void changed(AggregateKey key, Object before, Object after) {
		OpenBatch open = current.get();
		if (open == null) {
			if (Objects.equals(before, after)) {
				return;
			}
			throw new IllegalStateException("Mudança fora de um lote do histórico (" + key.type() + " " + key.id()
					+ "): abra com ChangeRecorder.within");
		}
		current.set(open.record(key, before, after));
	}

	/** Marca o lote aberto como o desfazer de {@code batchId}. */
	void undoing(long batchId) {
		OpenBatch open = current.get();
		if (open == null) {
			throw new IllegalStateException("Desfazer fora de um lote do histórico");
		}
		current.set(open.undoing(batchId));
	}
}
