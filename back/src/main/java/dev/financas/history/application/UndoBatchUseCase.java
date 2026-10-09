package dev.financas.history.application;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;

import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import dev.financas.history.domain.AggregateKey;
import dev.financas.history.domain.ChangeBatch;
import dev.financas.history.domain.ChangeCause;
import dev.financas.history.domain.UndoStep;

/**
 * Caso de uso: desfazer um lote (ADR-0010, entrega 3; ADR-0016).
 *
 * <ol>
 * <li><b>Conflito pelo estado:</b> cada agregado do lote precisa estar exatamente como o lote o
 * deixou. Se algo mudou depois, nada é feito e a resposta lista os lotes posteriores que mexeram
 * nas mesmas coisas e ainda têm efeito ({@link UndoConflictException}): um lote desfeito e o
 * desfazer dele se anulam e ficam de fora.</li>
 * <li>Aplica os "antes" na ordem do {@link ChangeBatch#undoSteps}, num lote novo ({@code UNDO})
 * ligado ao desfeito. Os passos seguidos do mesmo tipo vão de uma vez ao
 * {@link TrackedAggregate#restore}, porque juntar e separar movem fatos entre transações e o
 * meio do caminho não fecha. Desfazer o desfazer é refazer.</li>
 * </ol>
 */
@Component
public class UndoBatchUseCase {

	private final ChangeHistory history;

	private final ChangeRecorder recorder;

	private final TrackedAggregates tracked;

	public UndoBatchUseCase(ChangeHistory history, ChangeRecorder recorder, TrackedAggregates tracked) {
		this.history = history;
		this.recorder = recorder;
		this.tracked = tracked;
	}

	/** @return o id do lote do desfazer; nulo se nada mudou */
	@Transactional
	public Long execute(long batchId) {
		ChangeBatch batch = history.find(batchId)
			.orElseThrow(() -> new NoSuchElementException("O lote " + batchId + " não existe"));
		List<UndoStep> steps = batch.undoSteps();
		List<AggregateKey> conflicts = batch.conflicts(this::current);
		if (!conflicts.isEmpty()) {
			throw new UndoConflictException(
					history.laterTouching(batchId, conflicts).stream().filter(this::stillHasEffect).toList());
		}
		recorder.within(ChangeCause.UNDO, () -> {
			recorder.undoing(batchId);
			recorder.describe(batch.undoSummary());
			Map<AggregateKey, Object> before = new LinkedHashMap<>();
			steps.forEach(step -> before.put(step.key(), current(step.key())));
			for (List<UndoStep> run : runsOfTheSameType(steps)) {
				restore(run);
			}
			before.forEach((key, state) -> recorder.changed(key, state, current(key)));
		});
		return recorder.lastBatchId();
	}

	/**
	 * O lote ainda muda o estado? Não, se foi desfeito; um desfazer só tem efeito se o encadeamento
	 * até o lote original tem um número par de desfazeres (o refazer de um desfazer, por exemplo).
	 */
	private boolean stillHasEffect(ChangeHistory.BatchSummary batch) {
		if (batch.undoneBy() != null) {
			return false;
		}
		int undos = 0;
		Long target = batch.undoes();
		while (target != null) {
			undos++;
			target = history.find(target).map(ChangeBatch::undoes).orElse(null);
		}
		return undos % 2 == 0;
	}

	private Object current(AggregateKey key) {
		return tracked.get(key.type()).find(key.id()).orElse(null);
	}

	private void restore(List<UndoStep> run) {
		TrackedAggregate<Object> aggregate = tracked.get(run.getFirst().key().type());
		List<Object> states = new ArrayList<>();
		List<Long> removed = new ArrayList<>();
		for (UndoStep step : run) {
			if (step.removes()) {
				removed.add(step.key().id());
			}
			else {
				states.add(step.state());
			}
		}
		aggregate.restore(states, removed);
	}

	private static List<List<UndoStep>> runsOfTheSameType(List<UndoStep> steps) {
		List<List<UndoStep>> runs = new ArrayList<>();
		for (UndoStep step : steps) {
			if (runs.isEmpty() || !runs.getLast().getFirst().key().type().equals(step.key().type())) {
				runs.add(new ArrayList<>());
			}
			runs.getLast().add(step);
		}
		return runs;
	}
}
