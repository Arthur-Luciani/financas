package dev.financas.classification.application.rule;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import dev.financas.classification.application.Labels;
import dev.financas.classification.domain.classifier.Classifier;
import dev.financas.classification.domain.preview.RulePreview;
import dev.financas.classification.domain.rule.Rule;
import dev.financas.classification.domain.rule.RuleOrder;
import dev.financas.ledger.domain.transaction.Transaction;
import org.jspecify.annotations.Nullable;

/**
 * A prévia de uma mudança no cadastro (ADR-0012, item 5) pronta para a tela: as regras em prosa e as
 * transações com data, valor e nome.
 *
 * @param draftId    a regra simulada ({@code -1} se nova); nulo ao excluir ou mexer só no favorecido
 * @param changes    o que muda: as pendentes, a transação da correção e o nome das já classificadas
 * @param classified as já classificadas que mudariam só com "aplicar também" ({@code adopt}; ADR-0033,
 *                   item 3)
 * @param matchCount quantas transações a regra casa (mudem ou não)
 */
public record PreviewReport(@Nullable Long draftId, List<Change> changes, List<Change> classified,
		List<RuleCount> takenFrom, List<RuleCount> shadowedBy, List<Manual> manual, int matchCount) {

	/**
	 * Uma transação que muda.
	 *
	 * @param amount       a soma dos fatos, no sinal do livro
	 * @param pendingAfter volta para a revisão
	 */
	public record Change(long transactionId, LocalDate date, BigDecimal amount, String nameBefore, String nameAfter,
			@Nullable Long accountBefore, @Nullable Long accountAfter, boolean extraordinaryBefore, boolean extraordinaryAfter,
			boolean pendingAfter) {
	}

	public record RuleCount(long ruleId, String label, int count) {
	}

	/** Uma manual que a regra casa (pode passar a segui-la). */
	public record Manual(long transactionId, LocalDate date, BigDecimal amount, String name, @Nullable Long accountId) {
	}

	/**
	 * Compara o cadastro de agora com o simulado e monta o relatório da prévia.
	 *
	 * @param now   o cadastro de agora (os nomes das manuais)
	 * @param after o cadastro simulado (a prosa das regras que escondem a nova)
	 */
	public static PreviewReport of(RulePreview.Result result, Classifier now, Classifier after) {
		return new PreviewReport(result.draftId(), changes(result.changes()), changes(result.classified()),
				counts(result.takenFrom(), now), counts(result.shadowedBy(), after),
				result.manual().stream().map(tx -> manual(tx, now)).toList(), result.matchCount());
	}

	/**
	 * A prévia lote a lote (#558, etapa 5): cada lote do histórico vem com o cadastro de agora e o simulado dele (o
	 * classificador sob demanda das transações do lote), e o relatório junta os lotes como se fosse uma passada só. As
	 * listas voltam da mais recente; as contagens somam por regra, na ordem efetiva.
	 */
	public static final class Combined {

		private static final Comparator<Change> CHANGE_RECENT_FIRST = Comparator.comparing(Change::date)
			.thenComparingLong(Change::transactionId)
			.reversed();

		private static final Comparator<Manual> MANUAL_RECENT_FIRST = Comparator.comparing(Manual::date)
			.thenComparingLong(Manual::transactionId)
			.reversed();

		private final List<Change> changes = new ArrayList<>();

		private final List<Change> classified = new ArrayList<>();

		private final List<Manual> manual = new ArrayList<>();

		private final Map<Long, RuleCount> takenFrom = new LinkedHashMap<>();

		private final Map<Long, RuleCount> shadowedBy = new LinkedHashMap<>();

		/** As regras das contagens, para a ordem efetiva: as de agora (a simulada nunca é contada). */
		private final Map<Long, Rule> rules = new LinkedHashMap<>();

		private @Nullable Long draftId;

		private int matchCount;

		/** @param draftId a regra simulada, se já se sabe (a prévia de um histórico sem transações não tem lote) */
		public Combined(@Nullable Long draftId) {
			this.draftId = draftId;
		}

		/** Junta um lote: o resultado dele, com o cadastro de agora e o simulado do lote. */
		public Combined add(RulePreview.Result result, Classifier now, Classifier after) {
			PreviewReport part = of(result, now, after);
			draftId = part.draftId();
			changes.addAll(part.changes());
			classified.addAll(part.classified());
			manual.addAll(part.manual());
			merge(takenFrom, part.takenFrom(), now, after);
			merge(shadowedBy, part.shadowedBy(), now, after);
			matchCount += part.matchCount();
			return this;
		}

		private void merge(Map<Long, RuleCount> into, List<RuleCount> counts, Classifier now, Classifier after) {
			for (RuleCount count : counts) {
				into.merge(count.ruleId(), count,
						(a, b) -> new RuleCount(a.ruleId(), a.label(), a.count() + b.count()));
				now.rule(count.ruleId())
					.or(() -> after.rule(count.ruleId()))
					.ifPresent(rule -> rules.putIfAbsent(rule.id(), rule));
			}
		}

		public PreviewReport report() {
			return new PreviewReport(draftId, changes.stream().sorted(CHANGE_RECENT_FIRST).toList(),
					classified.stream().sorted(CHANGE_RECENT_FIRST).toList(), ordered(takenFrom), ordered(shadowedBy),
					manual.stream().sorted(MANUAL_RECENT_FIRST).toList(), matchCount);
		}

		private List<RuleCount> ordered(Map<Long, RuleCount> counts) {
			List<RuleCount> result = new ArrayList<>();
			for (Rule rule : RuleOrder.sorted(rules.values())) {
				RuleCount count = counts.get(rule.id());
				if (count != null) {
					result.add(count);
				}
			}
			return result;
		}
	}

	private static List<Change> changes(List<RulePreview.Change> changes) {
		return changes.stream()
			.map(c -> new Change(c.transaction().id(), c.transaction().date(), c.transaction().factsTotal(),
					c.nameBefore(), c.nameAfter(), c.accountBefore(), c.accountAfter(), c.extraordinaryBefore(),
					c.extraordinaryAfter(), c.pendingAfter()))
			.toList();
	}

	private static Manual manual(Transaction tx, Classifier now) {
		Long account = tx.isPending() || tx.counters().size() != 1 ? null : tx.counters().getFirst().account().id();
		return new Manual(tx.id(), tx.date(), tx.factsTotal(), now.resolve(tx).name(), account);
	}

	private static List<RuleCount> counts(List<RulePreview.RuleCount> counts, Classifier classifier) {
		return counts.stream()
			.map(c -> new RuleCount(c.ruleId(),
					classifier.rule(c.ruleId()).map(rule -> Labels.rule(rule, classifier)).orElse("regra " + c.ruleId()),
					c.count()))
			.toList();
	}
}
