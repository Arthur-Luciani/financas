package dev.financas.classification.application.rule;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import dev.financas.classification.application.Labels;
import dev.financas.classification.domain.classifier.Classifier;
import dev.financas.classification.domain.preview.RulePreview;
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
