package dev.financas.application.rule;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.UnaryOperator;

import org.springframework.stereotype.Component;

import dev.financas.application.category.CategoryRepository;
import dev.financas.application.history.Labels;
import dev.financas.application.payee.PayeeRepository;
import dev.financas.application.transaction.TransactionRepository;
import dev.financas.domain.payee.Payee;
import dev.financas.domain.rule.Classifier;
import dev.financas.domain.rule.Rule;
import dev.financas.domain.transaction.CategorySource;
import dev.financas.domain.transaction.Transaction;

/**
 * A previa de uma mudanca no cadastro (ADR-0012, item 5): compara o que o cadastro da a
 * cada transacao agora e depois da mudanca, sem gravar nada.
 *
 * <ul>
 * <li><b>muda:</b> as transacoes cujo nome, categoria ou extraordinario mudam;</li>
 * <li><b>tirada de:</b> quantas transacoes deixam de seguir cada regra existente;</li>
 * <li><b>escondida por:</b> regras acima da nova que continuam pegando transacoes que ela
 * casaria, no mesmo campo (nome, categoria ou extraordinario);</li>
 * <li><b>manuais:</b> as {@code MANUAL} que a regra casa - nao mudam, mas podem passar a
 * segui-la.</li>
 * </ul>
 */
@Component
public class RulePreviewer {

	/** Id de mentira da regra nova enquanto ela nao existe. */
	static final long DRAFT_ID = -1;

	private final TransactionRepository transactionRepository;
	private final PayeeRepository payeeRepository;
	private final CategoryRepository categoryRepository;
	private final Reclassifier reclassifier;

	public RulePreviewer(TransactionRepository transactionRepository, PayeeRepository payeeRepository,
			CategoryRepository categoryRepository, Reclassifier reclassifier) {
		this.transactionRepository = transactionRepository;
		this.payeeRepository = payeeRepository;
		this.categoryRepository = categoryRepository;
		this.reclassifier = reclassifier;
	}

	/**
	 * Uma transacao que muda.
	 *
	 * @param pendingAfter fica sem categoria (volta para a revisao)
	 */
	public record Change(long transactionId, LocalDate date, BigDecimal amount, String originalName,
			String nameBefore, String nameAfter, Long categoryBefore, Long categoryAfter, boolean extraordinaryBefore,
			boolean extraordinaryAfter, boolean pendingAfter) {
	}

	/** Uma regra existente e quantas transacoes ela perde (ou continua pegando). */
	public record RuleCount(long ruleId, int priority, String label, int count) {
	}

	/** Uma transacao escolhida a mao que a regra casa. */
	public record Manual(long transactionId, LocalDate date, BigDecimal amount, String name, Long categoryId,
			boolean extraordinary) {
	}

	/**
	 * @param draftId    a regra simulada: o id dela (edicao) ou {@link #DRAFT_ID} (nova);
	 *                   nulo ao excluir ou mexer so no favorecido
	 * @param takenFrom  regras que perdem transacoes para a nova
	 * @param shadowedBy regras acima que continuam pegando transacoes que a nova casaria
	 * @param matchCount quantas transacoes a regra casa (mudem ou nao); 0 sem regra
	 */
	public record Preview(Long draftId, List<Change> changes, List<RuleCount> takenFrom, List<RuleCount> shadowedBy,
			List<Manual> manual, int matchCount) {
	}

	/**
	 * A previa de uma mudanca.
	 *
	 * @param after  o cadastro depois da mudanca
	 * @param draft  a regra criada ou editada, ja com id ({@link #DRAFT_ID} se nova) e
	 *               prioridade; nula ao excluir ou mexer so no favorecido
	 * @param origin a transacao de onde a mudanca parte (a sidebar), ou nulo
	 * @param forced o que acontece com a transacao de origem antes de reaplicar (ela passa a
	 *               seguir o cadastro mesmo sendo {@code MANUAL})
	 */
	public Preview preview(Classifier after, Rule draft, Long origin, UnaryOperator<Transaction> forced) {
		Reclassifier.Suggester before = reclassifier.suggester();
		Reclassifier.Suggester next = new Reclassifier.Suggester(after, before.notSpendingId(), before.archived());
		Classifier now = before.classifier();

		List<Change> changes = new ArrayList<>();
		Map<Long, Integer> taken = new LinkedHashMap<>();
		Map<Long, Integer> shadowed = new LinkedHashMap<>();
		List<Manual> manual = new ArrayList<>();
		int matchCount = 0;
		for (Transaction t : transactionRepository.findAll()) {
			boolean isOrigin = origin != null && origin.equals(t.id());
			boolean follows = t.isPending() || t.categorySource() == CategorySource.RULE;
			Transaction simulated = isOrigin ? next.apply(forced.apply(t)) : follows ? next.apply(t) : t;

			Classifier.Name nameBefore = now.nameOf(t);
			Classifier.Name nameAfter = after.nameOf(simulated);
			boolean changed = !nameBefore.name().equals(nameAfter.name())
					|| !Objects.equals(t.categoryId(), simulated.categoryId())
					|| t.extraordinary() != simulated.extraordinary();
			if (changed) {
				changes.add(new Change(t.id(), t.date(), t.amount(), t.originalName(), nameBefore.name(),
						nameAfter.name(), t.categoryId(), simulated.categoryId(), t.extraordinary(),
						simulated.extraordinary(), simulated.isPending()));
				Optional<Rule> lost = now.followedRule(t);
				Optional<Rule> won = after.followedRule(simulated);
				if (follows && lost.isPresent() && !lost.get().id().equals(draftIdOf(draft))
						&& !won.map(Rule::id).equals(lost.map(Rule::id))) {
					taken.merge(lost.get().id(), 1, Integer::sum);
				}
			}

			if (draft == null) {
				continue;
			}
			Long payeeId = after.payees().of(t).map(Payee::id).orElse(null);
			if (!draft.matches(t, payeeId)) {
				continue;
			}
			matchCount++;
			if (t.categorySource() == CategorySource.MANUAL && !isOrigin) {
				manual.add(new Manual(t.id(), t.date(), t.amount(), now.nameOf(t).name(), t.categoryId(),
						t.extraordinary()));
			}
			shadowingRule(after, simulated, draft).ifPresent(r -> shadowed.merge(r.id(), 1, Integer::sum));
		}

		changes.sort(Comparator.comparing(Change::date).reversed());
		manual.sort(Comparator.comparing(Manual::date).reversed());
		return new Preview(draftIdOf(draft), changes, counts(now, taken), counts(after, shadowed), manual,
				matchCount);
	}

	/**
	 * A regra acima da simulada que fica com um campo que ela tambem define (nome, categoria
	 * ou extraordinario) nesta transacao.
	 */
	private static Optional<Rule> shadowingRule(Classifier after, Transaction t, Rule draft) {
		Optional<Rule> winner = Optional.empty();
		if (draft.categoryId() != null) {
			winner = after.categoryRule(t, Set.of()).filter(r -> !r.id().equals(draft.id()));
		}
		if (winner.isEmpty() && draft.title() != null) {
			winner = after.nameRule(t).filter(r -> !r.id().equals(draft.id()));
		}
		return winner.filter(r -> r.priority() < draft.priority()
				|| (r.priority() == draft.priority() && r.id() < draft.id()));
	}

	private static Long draftIdOf(Rule draft) {
		return draft == null ? null : draft.id();
	}

	private List<RuleCount> counts(Classifier classifier, Map<Long, Integer> byRule) {
		List<RuleCount> result = new ArrayList<>();
		for (Map.Entry<Long, Integer> e : byRule.entrySet()) {
			classifier.rules()
				.stream()
				.filter(r -> r.id().equals(e.getKey()))
				.findFirst()
				.ifPresent(r -> result.add(new RuleCount(r.id(), r.priority(),
						Labels.rule(r, payeeRepository, categoryRepository), e.getValue())));
		}
		result.sort(Comparator.comparingInt(RuleCount::priority));
		return result;
	}
}
