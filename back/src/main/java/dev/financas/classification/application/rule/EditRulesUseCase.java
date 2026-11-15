package dev.financas.classification.application.rule;

import java.time.YearMonth;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.UnaryOperator;

import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import dev.financas.classification.application.Also;
import dev.financas.classification.application.Labels;
import dev.financas.classification.application.Outcome;
import dev.financas.classification.application.Outcomes;
import dev.financas.classification.application.Reclassifier;
import dev.financas.classification.application.resolution.ResolutionRepository;
import dev.financas.classification.domain.classifier.Classifier;
import dev.financas.classification.domain.preview.RulePreview;
import dev.financas.classification.domain.rule.Rule;
import dev.financas.classification.domain.rule.RuleOrder;
import dev.financas.history.application.ChangeRecorder;
import dev.financas.history.application.Recorded;
import dev.financas.history.domain.ChangeCause;
import dev.financas.ledger.application.transaction.TransactionRepository;
import dev.financas.ledger.domain.account.Account;
import dev.financas.ledger.domain.account.AccountClass;
import dev.financas.ledger.domain.transaction.Transaction;

/**
 * Casos de uso da tela Regras (ADR-0012, item 6): listar com quantas transações seguem cada regra,
 * criar (no topo), editar no lugar, ligar e desligar, excluir, reordenar e a prévia de cada mudança.
 * O cadastro é reaplicado ao fim da alteração.
 */
@Component
public class EditRulesUseCase {

	private final RuleRepository rules;

	private final TransactionRepository transactions;

	private final Reclassifier reclassifier;

	private final ChangeRecorder recorder;

	private final Outcomes outcomes;

	private final ResolutionRepository resolutions;

	public EditRulesUseCase(RuleRepository rules, TransactionRepository transactions, Reclassifier reclassifier,
			ChangeRecorder recorder, Outcomes outcomes, ResolutionRepository resolutions) {
		this.rules = rules;
		this.transactions = transactions;
		this.reclassifier = reclassifier;
		this.recorder = recorder;
		this.outcomes = outcomes;
		this.resolutions = resolutions;
	}

	/**
	 * Uma regra na tela.
	 *
	 * @param label       a regra em prosa
	 * @param followCount quantas transações a seguem (dela vem o nome, a conta ou o extraordinário)
	 * @param lastMonth   o último mês com transação que a segue; nulo se nenhuma
	 */
	public record Entry(Rule rule, String label, int followCount, YearMonth lastMonth) {
	}

	/** Todas as regras, em ordem de prioridade, com o uso de cada uma agregado no banco (#558, etapa 3). */
	public List<Entry> list() {
		Map<Long, ResolutionRepository.RuleUse> uses = resolutions.ruleUses();
		List<Rule> registered = RuleOrder.sorted(rules.findAll());
		Classifier classifier = reclassifier.classifierFor(List.of(), Also.rules(registered));
		return registered
			.stream()
			.map(rule -> {
				ResolutionRepository.RuleUse use = uses.get(rule.id());
				return new Entry(rule, Labels.rule(rule, classifier, true), use == null ? 0 : use.count(),
						use == null ? null : YearMonth.from(use.last()));
			})
			.toList();
	}

	/**
	 * A regra gravada e o que ela ensinou (para o aviso).
	 *
	 * @param outcome o que a regra dá às próximas, com a contagem da alteração
	 */
	public record Saved(Rule rule, Outcome outcome) {
	}

	/** Cria a regra no topo. */
	@Transactional
	public Recorded<Saved> create(Rule rule) {
		return saved(recorder.recorded(ChangeCause.RULES, () -> {
			Classifier classifier = reclassifier.classifierFor(List.of(), Also.rules(rule));
			check(rule, classifier);
			Rule saved = saveOnTop(rule.withId(null));
			recorder.describe("Regra criada: " + Labels.rule(saved, classifier));
			return saved;
		}));
	}

	/** Edita no lugar (a prioridade fica a de antes); ligar e desligar também. */
	@Transactional
	public Recorded<Saved> update(long id, Rule rule) {
		return saved(recorder.recorded(ChangeCause.RULES, () -> {
			Rule current = rules.findExisting(id);
			Classifier classifier = reclassifier.classifierFor(List.of(), Also.rules(rule));
			check(rule, classifier);
			Rule saved = rules.save(rule.withId(id).withPriority(current.priority()));
			boolean onlySwitched = current.withEnabled(saved.enabled()).decidesTheSameAs(saved)
					&& current.enabled() != saved.enabled();
			recorder.describe((onlySwitched ? saved.enabled() ? "Regra ligada: " : "Regra desligada: " : "Regra editada: ")
					+ Labels.rule(saved, classifier));
			return saved;
		}));
	}

	/** A regra gravada com o que ela ensinou, contando as transações que a alteração mudou. */
	private Recorded<Saved> saved(Recorded<Rule> recorded) {
		Outcome outcome = Outcomes.rule(recorded.value(),
				reclassifier.classifierFor(List.of(), Also.rules(recorded.value())))
			.withAlong(outcomes.along(recorded.changeSetId(), null));
		return new Recorded<>(new Saved(recorded.value(), outcome), recorded.changeSetId());
	}

	@Transactional
	public Recorded<Void> delete(long id) {
		return recorder.recorded(ChangeCause.RULES, () -> {
			Rule current = rules.findExisting(id);
			rules.delete(id);
			recorder.describe(
					"Regra excluída: " + Labels.rule(current, reclassifier.classifierFor(List.of(), Also.rules(current))));
			return null;
		});
	}

	/** Põe as regras nesta ordem (a primeira vale antes): todas, uma vez cada. */
	@Transactional
	public Recorded<Void> reorder(List<Long> ids) {
		return recorder.recorded(ChangeCause.RULES, () -> {
			// a nova ordem cita todas as regras, uma vez cada: as lidas são as dela (#558, etapa 6)
			List<Rule> all = rules.findByIds(ids);
			if (ids.size() != rules.count()) {
				throw new IllegalArgumentException("A nova ordem precisa ter todas as regras, uma vez cada");
			}
			RuleOrder.changed(all, RuleOrder.reorder(all, ids)).forEach(rules::save);
			recorder.describe("Ordem das regras");
			return null;
		});
	}

	/** O que mudaria: sem id, uma regra nova no topo; com id, a regra editada no lugar. */
	public PreviewReport preview(Rule rule) {
		return preview(rule, Reclassifier.BATCH);
	}

	/**
	 * A prévia passando pelo histórico em lotes de {@code batch} (#558, etapa 5): cada lote com o classificador das
	 * transações dele; o relatório é o mesmo para qualquer tamanho.
	 */
	public PreviewReport preview(Rule rule, int batch) {
		Integer priority = rule.id() == null ? null : rules.findExisting(rule.id()).priority();
		check(rule, reclassifier.classifierFor(List.of(), Also.rules(rule)));
		PreviewReport.Combined combined = new PreviewReport.Combined(rule.id() == null ? RulePreview.DRAFT_ID : rule.id());
		Reclassifier.inBatches(transactions::findBatch, batch, lot -> {
			Classifier now = reclassifier.classifierFor(lot, Also.rules(rule));
			Rule draft = priority == null ? rule.withId(RulePreview.DRAFT_ID).withPriority(topPriority(now))
					: rule.withPriority(priority);
			List<Rule> after = new ArrayList<>(now.rules());
			after.removeIf(r -> r.id().equals(draft.id()));
			after.add(draft);
			Classifier with = now.withRules(after);
			combined.add(RulePreview.of(lot, now, with, draft, null, UnaryOperator.identity()), now, with);
		});
		return combined.report();
	}

	/** O que mudaria ao excluir a regra: o que volta para a revisão ou cai na regra de baixo. */
	public PreviewReport previewDelete(long id) {
		return previewDelete(id, Reclassifier.BATCH);
	}

	/** A prévia da exclusão em lotes de {@code batch}, como {@link #preview(Rule, int)}. */
	public PreviewReport previewDelete(long id, int batch) {
		rules.findExisting(id);
		PreviewReport.Combined combined = new PreviewReport.Combined(null);
		Reclassifier.inBatches(transactions::findBatch, batch, lot -> {
			Classifier now = reclassifier.classifierFor(lot);
			Classifier without = now.withRules(now.rules().stream().filter(r -> r.id() != id).toList());
			combined.add(RulePreview.of(lot, now, without, null, null, UnaryOperator.identity()), now, without);
		});
		return combined.report();
	}

	/** Grava a regra nova (sem id) no topo da lista, renumerando as outras; devolve a gravada. Numa alteração. */
	public Rule saveOnTop(Rule rule) {
		// acima da que vale primeiro, sem renumerar as outras (#558, etapa 6)
		return rules.save(rule.withPriority(rules.minPriority().orElse(2) - 1));
	}

	/**
	 * Põe {@code moved} logo acima de {@code above} na ordem manual, mexendo só nas regras entre as duas (#558, etapa
	 * 6): elas trocam de lugar entre as prioridades que já tinham, e as de fora ficam como estão.
	 */
	public void putAbove(Rule moved, Rule above) {
		int from = Math.min(moved.priority(), above.priority());
		int to = Math.max(moved.priority(), above.priority());
		List<Rule> slice = rules.findByPriorityBetween(from, to);
		List<Integer> priorities = slice.stream().map(Rule::priority).toList();
		List<Rule> ordered = new ArrayList<>(slice);
		ordered.removeIf(rule -> rule.id().equals(moved.id()));
		int at = 0;
		while (at < ordered.size() && !ordered.get(at).id().equals(above.id())) {
			at++;
		}
		ordered.add(at, moved);
		Map<Long, Integer> before = new HashMap<>();
		slice.forEach(rule -> before.put(rule.id(), rule.priority()));
		for (int i = 0; i < ordered.size(); i++) {
			Rule next = ordered.get(i).withPriority(priorities.get(i));
			if (!before.get(next.id()).equals(next.priority())) {
				rules.save(next);
			}
		}
	}

	/** A prioridade de quem fica acima de todas (para simular uma regra nova). */
	public static int topPriority(Classifier classifier) {
		return classifier.rules().stream().mapToInt(Rule::priority).min().orElse(1) - 1;
	}

	/**
	 * As validações da regra que dependem do cadastro: as contas e o favorecido existem, e a conta dada
	 * é uma classificação e não está arquivada.
	 */
	public static void check(Rule rule, Classifier classifier) {
		Long counter = rule.then().counterAccountId();
		if (counter != null) {
			Account account = classifier.account(counter)
				.orElseThrow(() -> new IllegalArgumentException("A conta " + counter + " não existe"));
			if (account.klass() == AccountClass.EQUITY) {
				throw new IllegalArgumentException("\"" + account.name() + "\" não é uma classificação");
			}
			if (account.archived()) {
				throw new IllegalStateException("\"" + account.name() + "\" está arquivada");
			}
		}
		Long accountId = rule.when().accountId();
		if (accountId != null && classifier.account(accountId).isEmpty()) {
			throw new IllegalArgumentException("A conta " + accountId + " não existe");
		}
		Long payeeId = rule.when().payeeId();
		if (payeeId != null && classifier.payees().byId(payeeId).isEmpty()) {
			throw new IllegalArgumentException("O favorecido " + payeeId + " não existe");
		}
	}
}
