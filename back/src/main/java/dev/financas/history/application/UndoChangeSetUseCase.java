package dev.financas.history.application;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import dev.financas.history.domain.AggregateChange;
import dev.financas.history.domain.AggregateKey;
import dev.financas.history.domain.ChangeSet;
import dev.financas.history.domain.ChangeCause;
import dev.financas.history.domain.UndoStep;

/**
 * Caso de uso: desfazer uma alteração (ADR-0010, entrega 3; ADR-0016).
 *
 * <ol>
 * <li><b>Conflito pelo estado:</b> cada agregado da alteração precisa estar como a alteração o deixou, fora
 * os fatos que a fonte revisou depois ({@link TrackedAggregate#withFactsOf}). Se algo mais mudou,
 * nada é feito e a resposta lista as alterações posteriores que mexeram nas mesmas coisas e ainda têm
 * efeito ({@link UndoConflictException}): uma alteração desfeita e o desfazer dela se anulam e ficam de
 * fora.</li>
 * <li>Aplica os "antes" na ordem do {@link ChangeSet#undoSteps}, com os fatos de agora, numa alteração
 * nova ({@code UNDO}) ligada à desfeita. Os passos seguidos do mesmo tipo vão de uma vez ao
 * {@link TrackedAggregate#restore}, porque juntar e separar movem fatos entre transações e o
 * meio do caminho não fecha. Desfazer o desfazer é refazer.</li>
 * </ol>
 */
@Component
public class UndoChangeSetUseCase {

	private final ChangeHistory history;

	private final ChangeRecorder recorder;

	private final TrackedAggregates tracked;

	public UndoChangeSetUseCase(ChangeHistory history, ChangeRecorder recorder, TrackedAggregates tracked) {
		this.history = history;
		this.recorder = recorder;
		this.tracked = tracked;
	}

	/**
	 * Desfaz uma alteração e devolve a alteração do desfazer.
	 *
	 * Cada tipo de agregado é lido em lote (#565): o estado de agora de todos os da alteração numa leitura por tipo,
	 * que serve ao conflito, ao "antes" do registro e aos fatos dos estados que voltam; e o "depois", do banco, numa
	 * leitura por tipo depois de restaurar.
	 *
	 * @return o id da alteração do desfazer; nulo se nada mudou
	 */
	@Transactional
	public Long execute(long changeSetId) {
		Map<Long, ChangeSet> read = new HashMap<>();
		ChangeSet changeSet = find(read, changeSetId)
			.orElseThrow(() -> new NoSuchElementException("A alteração " + changeSetId + " não existe"));
		List<UndoStep> steps = changeSet.undoSteps();
		Map<AggregateKey, Object> now = current(changeSet.changes().stream().map(AggregateChange::key).toList());
		Set<AggregateKey> asLeft = sameApartFromFacts(changeSet.changes()
			.stream()
			.map(change -> new Comparison(change.key(), now.get(change.key()), change.after()))
			.toList());
		List<AggregateKey> conflicts = changeSet.conflicts((key, after) -> asLeft.contains(key));
		if (!conflicts.isEmpty()) {
			throw new UndoConflictException(history.laterTouching(changeSetId, conflicts)
				.stream()
				.filter(later -> stillHasEffect(read, later))
				.filter(later -> later.cause().undoable() || !onlyRevisedFacts(read, later.id(), conflicts))
				.toList());
		}
		recorder.within(ChangeCause.UNDO, () -> {
			recorder.undoing(changeSetId);
			recorder.describe(changeSet.undoSummary());
			Map<String, List<Object>> statesByType = statesByType(steps);
			Set<String> restored = new HashSet<>();
			for (List<UndoStep> run : runsOfTheSameType(steps)) {
				String type = run.getFirst().key().type();
				boolean first = restored.add(type);
				if (first) {
					// antes do primeiro trecho do tipo, depois dos trechos de outros tipos que vieram antes (uma conta
					// restaurada esquece as contas lidas): o que os trechos dele vão conferir, numa leitura (#565)
					tracked.get(type).prepare(statesByType.getOrDefault(type, List.of()));
				}
				// um tipo já restaurado pode ter movido fatos entre os do mesmo tipo (juntar e separar): então os de
				// agora deste trecho são relidos; os outros tipos não mexem neles
				Map<AggregateKey, Object> before = first ? now : current(run.stream().map(UndoStep::key).toList());
				restore(run, before);
			}
			// na ordem dos passos, como antes: é a ordem em que o desfazer fica no histórico
			List<AggregateKey> keys = steps.stream().map(UndoStep::key).toList();
			Map<AggregateKey, Object> after = current(keys);
			keys.forEach(key -> recorder.changed(key, now.get(key), after.get(key)));
		});
		return recorder.lastChangeSetId();
	}

	/** A alteração, lida uma vez só neste desfazer. */
	private Optional<ChangeSet> find(Map<Long, ChangeSet> read, long changeSetId) {
		ChangeSet known = read.get(changeSetId);
		if (known != null) {
			return Optional.of(known);
		}
		Optional<ChangeSet> found = history.find(changeSetId);
		found.ifPresent(changeSet -> read.put(changeSetId, changeSet));
		return found;
	}

	/**
	 * A alteração ainda muda o estado? Não, se foi desfeita; um desfazer só tem efeito se o encadeamento
	 * até a alteração original tem um número par de desfazeres (o refazer de um desfazer, por exemplo).
	 */
	private boolean stillHasEffect(Map<Long, ChangeSet> read, ChangeHistory.ChangeSetSummary changeSet) {
		if (changeSet.undoneBy() != null) {
			return false;
		}
		int undos = 0;
		Long target = changeSet.undoes();
		while (target != null) {
			undos++;
			target = find(read, target).map(ChangeSet::undoes).orElse(null);
		}
		return undos % 2 == 0;
	}

	/**
	 * A alteração da fonte só revisou fatos nestes agregados? Então ela não é o que impede: o desfazer
	 * passa por cima das revisões, e a lista mostra só as decisões a desfazer antes.
	 */
	private boolean onlyRevisedFacts(Map<Long, ChangeSet> read, long changeSetId, List<AggregateKey> keys) {
		List<AggregateChange> changes = find(read, changeSetId).orElseThrow()
			.changes()
			.stream()
			.filter(change -> keys.contains(change.key()))
			.toList();
		if (changes.stream().anyMatch(change -> change.before() == null || change.after() == null)) {
			return false;
		}
		return sameApartFromFacts(
				changes.stream().map(change -> new Comparison(change.key(), change.after(), change.before())).toList())
			.size() == changes.size();
	}

	/** O estado de agora de cada agregado, numa leitura por tipo; o que não existe fica nulo. */
	private Map<AggregateKey, Object> current(List<AggregateKey> keys) {
		Map<String, List<Long>> idsByType = new LinkedHashMap<>();
		keys.forEach(key -> idsByType.computeIfAbsent(key.type(), type -> new ArrayList<>()).add(key.id()));
		Map<AggregateKey, Object> states = new HashMap<>();
		idsByType.forEach((type, ids) -> tracked.get(type)
			.findByIds(ids)
			.forEach((id, state) -> states.put(new AggregateKey(type, id), state)));
		return states;
	}

	/** Um estado a comparar com a referência, descontados os fatos (nulo = o agregado não existe). */
	private record Comparison(AggregateKey key, Object state, Object reference) {
	}

	/**
	 * As chaves cujo estado, com os fatos da referência, é o mesmo que a referência; com um nulo, só se os dois são
	 * nulos. Os fatos de cada tipo são lidos de uma vez ({@link TrackedAggregate#withFactsOf(List, List)}).
	 */
	private Set<AggregateKey> sameApartFromFacts(List<Comparison> comparisons) {
		Set<AggregateKey> same = new HashSet<>();
		Map<String, List<Comparison>> byType = new LinkedHashMap<>();
		for (Comparison comparison : comparisons) {
			if (comparison.state() == null || comparison.reference() == null) {
				if (Objects.equals(comparison.state(), comparison.reference())) {
					same.add(comparison.key());
				}
			}
			else {
				byType.computeIfAbsent(comparison.key().type(), type -> new ArrayList<>()).add(comparison);
			}
		}
		byType.forEach((type, ofType) -> {
			TrackedAggregate<Object> aggregate = tracked.get(type);
			List<Object> references = ofType.stream().map(Comparison::reference).toList();
			List<Object> withFacts = aggregate.withFactsOf(ofType.stream().map(Comparison::state).toList(),
					references);
			for (int i = 0; i < ofType.size(); i++) {
				if (aggregate.sameState(withFacts.get(i), references.get(i))) {
					same.add(ofType.get(i).key());
				}
			}
		});
		return same;
	}

	/** Os estados que voltam de cada tipo, em todos os trechos dele: o que o {@link TrackedAggregate#prepare} lê. */
	private static Map<String, List<Object>> statesByType(List<UndoStep> steps) {
		Map<String, List<Object>> statesByType = new LinkedHashMap<>();
		for (UndoStep step : steps) {
			if (!step.removes()) {
				statesByType.computeIfAbsent(step.key().type(), type -> new ArrayList<>()).add(step.state());
			}
		}
		return statesByType;
	}

	/** Restaura o trecho com os fatos de agora ({@code now}, que tem o estado atual de cada agregado do trecho). */
	private void restore(List<UndoStep> run, Map<AggregateKey, Object> now) {
		TrackedAggregate<Object> aggregate = tracked.get(run.getFirst().key().type());
		List<Object> states = new ArrayList<>();
		List<Object> references = new ArrayList<>();
		List<Long> removed = new ArrayList<>();
		for (UndoStep step : run) {
			if (step.removes()) {
				removed.add(step.key().id());
			}
			else {
				states.add(step.state());
				references.add(now.get(step.key()));
			}
		}
		aggregate.restore(aggregate.withFactsOf(states, references), removed);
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
