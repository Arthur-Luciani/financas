package dev.financas.history.domain;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Um lote em andamento (ADR-0010): as mudanças anotadas até agora. Imutável; cada anotação
 * devolve um lote novo.
 *
 * <ul>
 * <li>Várias gravações do mesmo agregado viram uma mudança: o primeiro antes e o último depois.</li>
 * <li>Gravar sem mudar não entra; o que voltou ao que era sai do lote.</li>
 * <li>Lote sem mudança não é gravado ({@link #isEmpty}).</li>
 * </ul>
 *
 * @param summary nulo enquanto o caso de uso não descreveu o lote
 * @param undoes  o lote que este desfaz; nulo se não é um desfazer
 */
public record OpenBatch(ChangeCause cause, String summary, Long undoes, List<AggregateChange> changes) {

	public OpenBatch {
		Objects.requireNonNull(cause, "cause must not be null");
		changes = List.copyOf(changes);
	}

	public static OpenBatch of(ChangeCause cause) {
		return new OpenBatch(cause, null, null, List.of());
	}

	/** Anota que o agregado {@code key} passou de {@code before} a {@code after}. */
	public OpenBatch record(AggregateKey key, Object before, Object after) {
		List<AggregateChange> next = new ArrayList<>(changes);
		int index = indexOf(key);
		Object first = index < 0 ? before : changes.get(index).before();
		if (Objects.equals(first, after)) {
			if (index >= 0) {
				next.remove(index);
			}
		}
		else if (index < 0) {
			next.add(new AggregateChange(key, first, after));
		}
		else {
			next.set(index, new AggregateChange(key, first, after));
		}
		return new OpenBatch(cause, summary, undoes, next);
	}

	/** O texto do lote para a tela; a última descrição vale. */
	public OpenBatch describe(String newSummary) {
		return new OpenBatch(cause, newSummary, undoes, changes);
	}

	/** Marca este lote como o desfazer de {@code batchId}. */
	public OpenBatch undoing(long batchId) {
		return new OpenBatch(cause, summary, batchId, changes);
	}

	public boolean isEmpty() {
		return changes.isEmpty();
	}

	/** A descrição do caso de uso, ou o nome da causa. */
	@Override
	public String summary() {
		return summary != null ? summary : cause.label();
	}

	private int indexOf(AggregateKey key) {
		for (int i = 0; i < changes.size(); i++) {
			if (changes.get(i).key().equals(key)) {
				return i;
			}
		}
		return -1;
	}
}
