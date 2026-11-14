package dev.financas.classification.application.rule;

import java.time.YearMonth;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.UnaryOperator;
import java.util.stream.Stream;

import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import dev.financas.classification.application.Also;
import dev.financas.classification.application.Labels;
import dev.financas.classification.application.Outcome;
import dev.financas.classification.application.Outcomes;
import dev.financas.classification.application.Reclassifier;
import dev.financas.classification.domain.classifier.Classifier;
import dev.financas.classification.domain.classifier.Resolution;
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

	public EditRulesUseCase(RuleRepository rules, TransactionRepository transactions, Reclassifier reclassifier,
			ChangeRecorder recorder, Outcomes outcomes) {
		this.rules = rules;
		this.transactions = transactions;
		this.reclassifier = reclassifier;
		this.recorder = recorder;
		this.outcomes = outcomes;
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

	/** Todas as regras, em ordem de prioridade. */
	public List<Entry> list() {
		Map<Long, Integer> counts = new HashMap<>();
		Map<Long, YearMonth> last = new HashMap<>();
		List<Transaction> all = transactions.findAll();
		List<Rule> registered = RuleOrder.sorted(rules.findAll());
		Classifier classifier = reclassifier.classifierFor(List.of(), Also.rules(registered));
		Map<Long, Resolution> resolutions = reclassifier.resolutionsOf(all);
		for (Transaction tx : all) {
			Resolution r = resolutions.get(tx.id());
			Set<Long> following = new HashSet<>();
			Stream.of(r.accountRuleId(), r.nameRuleId(), r.extraordinaryRuleId())
				.filter(Objects::nonNull)
				.forEach(following::add);
			for (Long id : following) {
				counts.merge(id, 1, Integer::sum);
				last.merge(id, YearMonth.from(tx.date()), (a, b) -> a.isAfter(b) ? a : b);
			}
		}
		return registered
			.stream()
			.map(rule -> new Entry(rule, Labels.rule(rule, classifier, true), counts.getOrDefault(rule.id(), 0),
					last.get(rule.id())))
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
			List<Rule> all = rules.findAll();
			RuleOrder.changed(all, RuleOrder.reorder(all, ids)).forEach(rules::save);
			recorder.describe("Ordem das regras");
			return null;
		});
	}

	/** O que mudaria: sem id, uma regra nova no topo; com id, a regra editada no lugar. */
	public PreviewReport preview(Rule rule) {
		List<Transaction> all = transactions.findAll();
		Classifier now = reclassifier.classifierFor(all, Also.rules(rule));
		List<Rule> after = new ArrayList<>(now.rules());
		Rule draft;
		if (rule.id() == null) {
			draft = rule.withId(RulePreview.DRAFT_ID).withPriority(topPriority(now));
		}
		else {
			Rule current = rules.findExisting(rule.id());
			after.removeIf(r -> r.id().equals(rule.id()));
			draft = rule.withPriority(current.priority());
		}
		check(draft, now);
		after.add(draft);
		Classifier with = now.withRules(after);
		return PreviewReport.of(
				RulePreview.of(all, now, with, draft, null, UnaryOperator.identity()), now, with);
	}

	/** O que mudaria ao excluir a regra: o que volta para a revisão ou cai na regra de baixo. */
	public PreviewReport previewDelete(long id) {
		rules.findExisting(id);
		List<Transaction> all = transactions.findAll();
		Classifier now = reclassifier.classifierFor(all);
		Classifier without = now.withRules(now.rules().stream().filter(r -> r.id() != id).toList());
		return PreviewReport.of(
				RulePreview.of(all, now, without, null, null, UnaryOperator.identity()), now,
				without);
	}

	/** Grava a regra nova (sem id) no topo da lista, renumerando as outras; devolve a gravada. Numa alteração. */
	public Rule saveOnTop(Rule rule) {
		List<Rule> all = rules.findAll();
		Rule saved = null;
		for (Rule changed : RuleOrder.changed(all, RuleOrder.onTop(all, rule))) {
			Rule result = rules.save(changed);
			if (changed.id() == null) {
				saved = result;
			}
		}
		return saved;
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
