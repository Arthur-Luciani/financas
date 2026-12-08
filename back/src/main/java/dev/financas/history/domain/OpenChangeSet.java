package dev.financas.history.domain;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * Uma alteração em andamento (ADR-0010): as mudanças anotadas até agora. Imutável; cada anotação
 * devolve uma alteração nova.
 *
 * <ul>
 * <li>Várias gravações do mesmo agregado viram uma mudança: o primeiro antes e o último depois.</li>
 * <li>Gravar sem mudar não entra; o que voltou ao que era sai da alteração.</li>
 * <li>Alteração sem mudança não é gravada ({@link #isEmpty}).</li>
 * </ul>
 *
 * @param summary nulo enquanto o caso de uso não descreveu a alteração
 * @param undoes  a alteração que esta desfaz; nulo se não é um desfazer
 */
public record OpenChangeSet(ChangeCause cause, String summary, Long undoes, List<AggregateChange> changes) {

	public OpenChangeSet {
		Objects.requireNonNull(cause, "cause must not be null");
		changes = List.copyOf(changes);
	}

	public static OpenChangeSet of(ChangeCause cause) {
		return new OpenChangeSet(cause, null, null, List.of());
	}

	/** Anota que o agregado {@code key} passou de {@code before} a {@code after}. */
	public OpenChangeSet record(AggregateKey key, Object before, Object after) {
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
		return new OpenChangeSet(cause, summary, undoes, next);
	}

	/** O texto da alteração para a tela; a última descrição vale. */
	public OpenChangeSet describe(String newSummary) {
		return new OpenChangeSet(cause, newSummary, undoes, changes);
	}

	/** Marca esta alteração como o desfazer de {@code changeSetId}. */
	public OpenChangeSet undoing(long changeSetId) {
		return new OpenChangeSet(cause, summary, changeSetId, changes);
	}

	/**
	 * A mudança anotada do agregado {@code key}: o primeiro antes e o último depois (nulo se foi apagado). Vazia se ele
	 * ainda não mudou nesta alteração, ou se voltou ao que era (aí o antes, se preciso, vem de novo do banco).
	 */
	public Optional<AggregateChange> changeOf(AggregateKey key) {
		int index = indexOf(key);
		return index < 0 ? Optional.empty() : Optional.of(changes.get(index));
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
