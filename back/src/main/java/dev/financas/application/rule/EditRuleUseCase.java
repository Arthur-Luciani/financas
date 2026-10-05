package dev.financas.application.rule;

import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import dev.financas.application.category.CategoryRepository;
import dev.financas.application.history.ChangeCause;
import dev.financas.application.history.ChangeRecorder;
import dev.financas.application.history.Labels;
import dev.financas.application.payee.PayeeRepository;
import dev.financas.application.transaction.TransactionRepository;
import dev.financas.domain.rule.Classifier;
import dev.financas.domain.rule.Rule;
import dev.financas.domain.transaction.Resolution;
import dev.financas.domain.transaction.Transaction;

/**
 * Casos de uso da tela Regras (ADR-0012, item 6): listar com quantas transacoes seguem cada
 * regra, criar (no topo), editar no lugar, ligar e desligar, excluir e reordenar - sempre
 * reaplicando o cadastro e devolvendo quantas transacoes mudaram - e a previa de cada uma
 * dessas mudancas, sem gravar.
 */
@Component
public class EditRuleUseCase {

	private final RuleRepository ruleRepository;
	private final PayeeRepository payeeRepository;
	private final CategoryRepository categoryRepository;
	private final TransactionRepository transactionRepository;
	private final Reclassifier reclassifier;
	private final RulePreviewer previewer;
	private final ChangeRecorder recorder;

	public EditRuleUseCase(RuleRepository ruleRepository, PayeeRepository payeeRepository,
			CategoryRepository categoryRepository, TransactionRepository transactionRepository,
			Reclassifier reclassifier, RulePreviewer previewer, ChangeRecorder recorder) {
		this.ruleRepository = ruleRepository;
		this.payeeRepository = payeeRepository;
		this.categoryRepository = categoryRepository;
		this.transactionRepository = transactionRepository;
		this.reclassifier = reclassifier;
		this.previewer = previewer;
		this.recorder = recorder;
	}

	/**
	 * Uma regra na tela.
	 *
	 * @param rule      a regra, com {@code matchCount}: quantas transacoes a seguem hoje (dela
	 *                  vem o nome, a categoria ou o extraordinario)
	 * @param label     a regra em prosa ("Beltrano · saída · R$ 55 → Futebol")
	 * @param payeeName o favorecido da condicao (apelido ou nome do extrato); nulo sem ele
	 * @param lastMonth o ultimo mes com transacao que segue a regra; nulo se nenhuma
	 */
	public record Entry(RuleView rule, String label, String payeeName, YearMonth lastMonth) {
	}

	/** Todas as regras, em ordem de prioridade. */
	public List<Entry> list() {
		Classifier classifier = reclassifier.classifier();
		Map<Long, Integer> counts = new HashMap<>();
		Map<Long, YearMonth> last = new HashMap<>();
		for (Transaction t : transactionRepository.findAll()) {
			// o gravado; o cadastro so resolve uma transacao que ainda nao tem
			Resolution r = t.resolution() != null ? t.resolution() : classifier.resolve(t);
			Set<Long> following = new HashSet<>();
			Stream.of(r.categoryRuleId(), r.nameRuleId(), r.extraordinaryRuleId())
				.filter(Objects::nonNull)
				.forEach(following::add);
			for (Long id : following) {
				counts.merge(id, 1, Integer::sum);
				last.merge(id, YearMonth.from(t.date()), (a, b) -> a.isAfter(b) ? a : b);
			}
		}
		Map<Long, String> payeeNames = new HashMap<>();
		classifier.payees().all().forEach(p -> payeeNames.put(p.id(), Labels.payee(p)));
		return classifier.rules()
			.stream()
			.map(r -> new Entry(RuleView.of(r, counts.getOrDefault(r.id(), 0)),
					Labels.rule(r, payeeRepository, categoryRepository),
					r.payeeId() == null ? null : payeeNames.get(r.payeeId()), last.get(r.id())))
			.toList();
	}

	/** Cria a regra no topo. @return quantas transacoes mudaram */
	@Transactional
	public int create(Rule rule) {
		return recorder.within(ChangeCause.RULES, () -> {
			check(rule);
			Rule saved = ruleRepository.save(rule.withId(null).withPriority(ruleRepository.topPriority()));
			recorder.describe("Regra criada: " + Labels.rule(saved, payeeRepository, categoryRepository));
			return reclassifier.reapply().size();
		});
	}

	/** Edita no lugar (a prioridade fica a de antes). @return quantas transacoes mudaram */
	@Transactional
	public int update(long id, Rule rule) {
		return recorder.within(ChangeCause.RULES, () -> {
			Rule current = find(id);
			check(rule);
			Rule saved = ruleRepository.save(rule.withId(id).withPriority(current.priority()));
			String what = current.enabled() != saved.enabled() && current.withEnabled(saved.enabled()).equals(saved)
					? (saved.enabled() ? "Regra ligada: " : "Regra desligada: ")
					: "Regra editada: ";
			recorder.describe(what + Labels.rule(saved, payeeRepository, categoryRepository));
			return reclassifier.reapply().size();
		});
	}

	/** @return quantas transacoes mudaram */
	@Transactional
	public int delete(long id) {
		return recorder.within(ChangeCause.RULES, () -> {
			Rule current = find(id);
			ruleRepository.deleteById(id);
			recorder.describe("Regra excluída: " + Labels.rule(current, payeeRepository, categoryRepository));
			return reclassifier.reapply().size();
		});
	}

	/**
	 * Poe as regras nesta ordem (a primeira vale antes). A lista precisa ter todas as regras,
	 * cada uma uma vez. @return quantas transacoes mudaram
	 */
	@Transactional
	public int reorder(List<Long> ids) {
		return recorder.within(ChangeCause.RULES, () -> {
			List<Rule> all = ruleRepository.findAll();
			if (ids.size() != all.size() || !new HashSet<>(ids).equals(
					all.stream().map(Rule::id).collect(Collectors.toSet()))) {
				throw new IllegalArgumentException("A nova ordem precisa ter todas as regras, uma vez cada");
			}
			Map<Long, Rule> byId = new HashMap<>();
			all.forEach(r -> byId.put(r.id(), r));
			List<Rule> ordered = new ArrayList<>();
			ids.forEach(id -> ordered.add(byId.get(id)));
			recorder.describe("Ordem das regras");
			RuleOrder.save(ruleRepository, ordered);
			return reclassifier.reapply().size();
		});
	}

	/**
	 * O que mudaria: com {@code rule.id()} nulo, uma regra nova no topo; com id, a regra
	 * editada no lugar (a prioridade dela, salvo outra dada) ou, com {@code delete}, excluida.
	 */
	public RulePreviewer.Preview preview(Rule rule, boolean delete) {
		Classifier classifier = reclassifier.classifier();
		List<Rule> rules = new ArrayList<>(classifier.rules());
		Rule draft;
		if (rule.id() == null) {
			int top = rules.stream().mapToInt(Rule::priority).min().orElse(1) - 1;
			draft = rule.withId(RulePreviewer.DRAFT_ID).withPriority(top);
		}
		else {
			Rule current = rules.stream()
				.filter(r -> r.id().equals(rule.id()))
				.findFirst()
				.orElseThrow(() -> new NoSuchElementException("Regra " + rule.id() + " não existe"));
			rules.remove(current);
			draft = rule.priority() == 0 ? rule.withPriority(current.priority()) : rule;
		}
		if (delete) {
			return previewer.preview(Classifier.of(classifier.payees(), rules), null, null, t -> t);
		}
		checkGeneric(classifier, draft);
		rules.add(draft);
		return previewer.preview(Classifier.of(classifier.payees(), rules), draft, null, t -> t);
	}

	private void check(Rule rule) {
		if (rule.categoryId() != null) {
			categoryRepository.findActive(rule.categoryId());
		}
		if (rule.payeeId() != null && payeeRepository.findById(rule.payeeId()).isEmpty()) {
			throw new IllegalArgumentException("Favorecido " + rule.payeeId() + " não existe");
		}
		checkGeneric(reclassifier.classifier(), rule);
	}

	private static void checkGeneric(Classifier classifier, Rule rule) {
		if (classifier.onlyIdentifiesGeneric(rule)) {
			throw new IllegalArgumentException(
					"Favorecido genérico agrega compras diferentes: acrescente uma condição (valor, descrição…)");
		}
	}

	private Rule find(long id) {
		return ruleRepository.findById(id).orElseThrow(() -> new NoSuchElementException("Regra " + id + " não existe"));
	}

	/** Os favorecidos cadastrados, para escolher o da condicao: id e nome, em ordem de nome. */
	public List<PayeeOption> payeeOptions() {
		return payeeRepository.findAll()
			.stream()
			.map(p -> new PayeeOption(p.id(), Labels.payee(p), p.isGeneric()))
			.sorted(Comparator.comparing(PayeeOption::name, String.CASE_INSENSITIVE_ORDER))
			.toList();
	}

	/** Um favorecido cadastrado para a condicao "favorecido e". */
	public record PayeeOption(long id, String name, boolean generic) {
	}
}
