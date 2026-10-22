package dev.financas.history.application;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.Objects;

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
 * <li><b>Conflito pelo estado:</b> cada agregado do lote precisa estar como o lote o deixou, fora
 * os fatos que a fonte revisou depois ({@link TrackedAggregate#withFactsOf}). Se algo mais mudou,
 * nada é feito e a resposta lista os lotes posteriores que mexeram nas mesmas coisas e ainda têm
 * efeito ({@link UndoConflictException}): um lote desfeito e o desfazer dele se anulam e ficam de
 * fora.</li>
 * <li>Aplica os "antes" na ordem do {@link ChangeBatch#undoSteps}, com os fatos de agora, num lote
 * novo ({@code UNDO}) ligado ao desfeito. Os passos seguidos do mesmo tipo vão de uma vez ao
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

	/**
	 * Desfaz um lote e devolve o lote do desfazer.
	 *
	 * @return o id do lote do desfazer; nulo se nada mudou
	 */
	@Transactional
	public Long execute(long batchId) {
		ChangeBatch batch = history.find(batchId)
			.orElseThrow(() -> new NoSuchElementException("O lote " + batchId + " não existe"));
		List<UndoStep> steps = batch.undoSteps();
		List<AggregateKey> conflicts = batch.conflicts(this::asLeft);
		if (!conflicts.isEmpty()) {
			throw new UndoConflictException(history.laterTouching(batchId, conflicts)
				.stream()
				.filter(this::stillHasEffect)
				.filter(later -> later.cause().undoable() || !onlyRevisedFacts(later.id(), conflicts))
				.toList());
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

	/**
	 * O lote da fonte só revisou fatos nestes agregados? Então ele não é o que impede: o desfazer
	 * passa por cima das revisões, e a lista mostra só as decisões a desfazer antes.
	 */
	private boolean onlyRevisedFacts(long batchId, List<AggregateKey> keys) {
		return history.find(batchId)
			.orElseThrow()
			.changes()
			.stream()
			.filter(change -> keys.contains(change.key()))
			.allMatch(change -> change.before() != null && change.after() != null
					&& sameApartFromFacts(change.key().type(), change.after(), change.before()));
	}

	private Object current(AggregateKey key) {
		return tracked.get(key.type()).find(key.id()).orElse(null);
	}

	/** O agregado está como o lote o deixou ({@code after}), descontadas as revisões da fonte? */
	private boolean asLeft(AggregateKey key, Object after) {
		Object now = current(key);
		if (now == null || after == null) {
			return Objects.equals(now, after);
		}
		return sameApartFromFacts(key.type(), now, after);
	}

	/** {@code state}, com os fatos de {@code reference}, é o mesmo estado que {@code reference}? */
	private boolean sameApartFromFacts(String type, Object state, Object reference) {
		TrackedAggregate<Object> aggregate = tracked.get(type);
		return aggregate.sameState(aggregate.withFactsOf(state, reference), reference);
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
				states.add(aggregate.withFactsOf(step.state(), aggregate.find(step.key().id()).orElse(null)));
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
