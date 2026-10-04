package dev.financas.application.rule;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.stereotype.Component;

import dev.financas.application.category.CategoryRepository;
import dev.financas.application.history.Labels;
import dev.financas.application.transaction.TransactionRepository;
import dev.financas.domain.payee.Payee;
import dev.financas.domain.rule.Classifier;
import dev.financas.domain.rule.Rule;
import dev.financas.domain.rule.TextMatch;
import dev.financas.domain.transaction.CategorySource;
import dev.financas.domain.transaction.Counterparty;
import dev.financas.domain.transaction.Transaction;

/**
 * Sugestoes de regra para uma transacao (ADR-0012, item 7), deterministicas e calculadas na
 * leitura:
 *
 * <ul>
 * <li><b>Correcao repetida</b> ({@link Kind#REPEATED}): 2 ou mais transacoes do mesmo
 * favorecido escolhidas a mao na mesma categoria. Para estabelecimento, vira a categoria
 * padrao do favorecido; para pessoa, so com o mesmo valor, e vira regra de valor (o
 * futebol, sem pegar o churrasco).</li>
 * <li><b>Nome parecido</b> ({@link Kind#SIMILAR}): o nome do extrato comeca igual a um
 * nome de um favorecido que ja tem categoria padrao, com pelo menos {@value #MIN_SIMILAR}
 * letras em comum: {@code AuroraVilanova} e Aurora. Vira "nome comeca com". O comeco, e
 * nao "contem", porque loja comeca pela marca e a cidade vem no fim: um favorecido
 * {@code VILANOVA} nao deve puxar toda compra em Vilanova.</li>
 * </ul>
 *
 * Favorecido generico e "sou eu" nao geram sugestao, nem nome de pessoa parecido; as que o
 * usuario dispensou somem.
 */
@Component
public class SuggestRulesUseCase {

	/** O trecho comum precisa ter pelo menos isto para "nome parecido". */
	static final int MIN_SIMILAR = 5;

	/** Escolhas a mao iguais a partir das quais vale sugerir. */
	static final int MIN_REPEATED = 2;

	public enum Kind {
		REPEATED, SIMILAR
	}

	/**
	 * A regra sugerida, no formato da sidebar: sem condicao alem do favorecido, e o padrao
	 * dele (categoria padrao); senao, uma regra.
	 */
	public record Proposal(boolean byPayee, TextMatch.Op counterpartyOp, String counterpartyText,
			BigDecimal amountMin, BigDecimal amountMax, String title, Long categoryId) {
	}

	/**
	 * Uma sugestao.
	 *
	 * @param signature identifica a sugestao para "nao sugerir de novo"
	 * @param text      a frase para a tela
	 * @param adopt     transacoes escolhidas a mao que passam a seguir a regra, se aceita
	 * @param reach     quantas transacoes mudam ao aceitar (sem contar as adotadas)
	 */
	public record Suggestion(String signature, Kind kind, String text, Proposal proposal, List<Long> adopt,
			int reach) {
	}

	private final TransactionRepository transactionRepository;
	private final CategoryRepository categoryRepository;
	private final Reclassifier reclassifier;
	private final AddRuleUseCase addRuleUseCase;
	private final DismissedSuggestionRepository dismissed;

	public SuggestRulesUseCase(TransactionRepository transactionRepository, CategoryRepository categoryRepository,
			Reclassifier reclassifier, AddRuleUseCase addRuleUseCase, DismissedSuggestionRepository dismissed) {
		this.transactionRepository = transactionRepository;
		this.categoryRepository = categoryRepository;
		this.reclassifier = reclassifier;
		this.addRuleUseCase = addRuleUseCase;
		this.dismissed = dismissed;
	}

	public List<Suggestion> forTransaction(long transactionId) {
		Transaction t = transactionRepository.findById(transactionId)
			.orElseThrow(() -> new NoSuchElementException("Transação " + transactionId + " não existe"));
		String key = t.counterpartyKey();
		if (key == null || Counterparty.isGeneric(key) || t.categorySource() == CategorySource.AUTO
				|| t.categorySource() == CategorySource.RULE) {
			return List.of();
		}
		Classifier classifier = reclassifier.classifier();
		Optional<Payee> payee = classifier.payees().of(t);
		if (payee.map(p -> p.self() || p.isGeneric()).orElse(false)) {
			return List.of();
		}
		Set<String> skip = dismissed.findAll();
		List<Suggestion> result = new ArrayList<>();
		repeated(t, classifier, payee).filter(s -> !skip.contains(s.signature())).ifPresent(result::add);
		if (result.isEmpty()) {
			similar(t, classifier).filter(s -> !skip.contains(s.signature())).ifPresent(result::add);
		}
		return result;
	}

	public void dismiss(String signature) {
		dismissed.add(signature);
	}

	private Optional<Suggestion> repeated(Transaction t, Classifier classifier, Optional<Payee> payee) {
		Set<String> keys = payee.map(p -> (Set<String>) p.aliases()).orElse(Set.of(t.counterpartyKey()));
		boolean person = Counterparty.looksLikePerson(t.counterpartyKey());
		List<Transaction> manual = transactionRepository.findAll()
			.stream()
			.filter(o -> o.categorySource() == CategorySource.MANUAL && o.categoryId() != null)
			.filter(o -> keys.contains(o.counterpartyKey()))
			.filter(o -> !person || o.amount().compareTo(t.amount()) == 0)
			.toList();
		Long category = t.categorySource() == CategorySource.MANUAL ? t.categoryId() : mostFrequent(manual);
		if (category == null) {
			return Optional.empty();
		}
		List<Transaction> same = manual.stream().filter(o -> category.equals(o.categoryId())).toList();
		if (same.size() < MIN_REPEATED) {
			return Optional.empty();
		}
		// o cadastro ja da essa categoria: nada a sugerir
		if (payee.map(Payee::defaultCategoryId).map(category::equals).orElse(false)
				|| classifier.categoryRule(t, Set.of()).map(r -> category.equals(r.categoryId())).orElse(false)) {
			return Optional.empty();
		}
		String name = payee.map(Labels::payee).orElse(t.originalName());
		String label = Labels.category(categoryRepository, category);
		if (!person) {
			Proposal proposal = new Proposal(true, null, null, null, null, null, category);
			int reach = addRuleUseCase.previewPayee(t.id(), null, category).changes().size();
			return Optional.of(new Suggestion("REPEATED:" + t.counterpartyKey() + ":" + category, Kind.REPEATED,
					"Você pôs " + same.size() + " de " + name + " em " + label + " à mão. Sempre que for " + name
							+ ", " + label + "?",
					proposal, List.of(), reach));
		}
		BigDecimal value = t.amount().abs();
		String title = mostFrequentTitle(same);
		Proposal proposal = new Proposal(true, null, null, value, value, title, category);
		List<Long> adopt = same.stream().map(Transaction::id).filter(id -> !id.equals(t.id())).toList();
		return Optional.of(new Suggestion("REPEATED:" + t.counterpartyKey() + ":" + category + ":" + value.toPlainString(),
				Kind.REPEATED,
				"Você pôs " + same.size() + " de R$ " + value.toPlainString() + " para " + name + " em " + label
						+ " à mão. Criar a regra?",
				proposal, adopt, reach(t, proposal)));
	}

	private Optional<Suggestion> similar(Transaction t, Classifier classifier) {
		String key = t.counterpartyKey();
		// nome de pessoa comecar igual (BELTRANO ...) nao diz nada
		if (key.length() < MIN_SIMILAR || Counterparty.looksLikePerson(key)) {
			return Optional.empty();
		}
		record Match(Payee payee, String text) {
		}
		Optional<Match> best = classifier.payees()
			.all()
			.stream()
			.filter(p -> p.defaultCategoryId() != null && !p.isGeneric() && !p.self() && !p.aliases().contains(key))
			.flatMap(p -> p.aliases()
				.stream()
				.filter(a -> !Counterparty.looksLikePerson(a))
				.map(a -> new Match(p, commonStart(key, a))))
			.filter(m -> m.text().length() >= MIN_SIMILAR)
			.max(Comparator.comparingInt(m -> m.text().length()));
		if (best.isEmpty()) {
			return Optional.empty();
		}
		Payee p = best.get().payee();
		String text = best.get().text();
		long category = p.defaultCategoryId();
		if (t.categorySource() == CategorySource.MANUAL && !Objects.equals(t.categoryId(), category)) {
			return Optional.empty();
		}
		Proposal proposal = new Proposal(false, TextMatch.Op.STARTS_WITH, text, null, null, p.nickname(), category);
		Rule rule = new Rule(null, 0, true, null, new TextMatch(TextMatch.Op.STARTS_WITH, text), null, Set.of(),
				Rule.directionOf(t), null, null, null, null, p.nickname(), category, false);
		List<Long> adopt = transactionRepository.findAll()
			.stream()
			.filter(o -> o.categorySource() == CategorySource.MANUAL && !o.id().equals(t.id())
					&& Objects.equals(o.categoryId(), category) && rule.matches(o, null))
			.map(Transaction::id)
			.toList();
		String label = Labels.category(categoryRepository, category);
		return Optional.of(new Suggestion("SIMILAR:" + key + ":" + text + ":" + category, Kind.SIMILAR,
				t.originalName() + " parece " + Labels.payee(p) + ". Tudo cujo nome começa com " + text + " em "
						+ label + "?",
				proposal, adopt, reach(t, proposal)));
	}

	/** O comeco comum de dois nomes normalizados, sem espaco sobrando ("AURORA"). */
	static String commonStart(String a, String b) {
		int n = 0;
		while (n < a.length() && n < b.length() && a.charAt(n) == b.charAt(n)) {
			n++;
		}
		return a.substring(0, n).strip();
	}

	/** Quantas mudam ao aceitar, pela previa da sidebar. */
	private int reach(Transaction t, Proposal p) {
		return addRuleUseCase.preview(new AddRuleUseCase.Command(t.id(), p.byPayee(), p.counterpartyOp(),
				p.counterpartyText(), null, null, null, p.amountMin(), p.amountMax(), null, null, p.title(),
				p.categoryId(), false, null, null))
			.changes()
			.size();
	}

	private static Long mostFrequent(List<Transaction> manual) {
		return manual.stream()
			.collect(Collectors.groupingBy(Transaction::categoryId, Collectors.counting()))
			.entrySet()
			.stream()
			.max(Map.Entry.<Long, Long>comparingByValue().thenComparing(Map.Entry.comparingByKey()))
			.map(Map.Entry::getKey)
			.orElse(null);
	}

	private static String mostFrequentTitle(List<Transaction> manual) {
		return manual.stream()
			.map(Transaction::title)
			.filter(Objects::nonNull)
			.collect(Collectors.groupingBy(Function.identity(), Collectors.counting()))
			.entrySet()
			.stream()
			.max(Map.Entry.comparingByValue())
			.map(Map.Entry::getKey)
			.orElse(null);
	}
}
