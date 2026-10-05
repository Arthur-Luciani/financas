package dev.financas.application.payee;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import org.springframework.stereotype.Component;

import dev.financas.application.rule.Reclassifier;
import dev.financas.application.rule.RuleView;
import dev.financas.application.transaction.TransactionRepository;
import dev.financas.domain.payee.Payee;
import dev.financas.domain.payee.PayeeBook;
import dev.financas.domain.rule.Classifier;
import dev.financas.domain.rule.Rule;
import dev.financas.domain.transaction.Counterparty;
import dev.financas.domain.transaction.Resolution;
import dev.financas.domain.transaction.Transaction;

/**
 * Caso de uso: a tela Favorecidos. Lista os cadastrados e as chaves do extrato ainda sem
 * cadastro, com o movimento de cada um e as sugestoes de juntar nomes cortados.
 */
@Component
public class ListPayeesUseCase {

	/**
	 * O Pix via Open Finance corta o nome em 25 caracteres: uma chave que e prefixo de
	 * outra, com pelo menos este tamanho, provavelmente e a mesma pessoa.
	 */
	static final int MIN_PREFIX_TO_SUGGEST = 20;

	private final TransactionRepository transactionRepository;
	private final Reclassifier reclassifier;

	public ListPayeesUseCase(TransactionRepository transactionRepository, Reclassifier reclassifier) {
		this.transactionRepository = transactionRepository;
		this.reclassifier = reclassifier;
	}

	/**
	 * Um favorecido na lista.
	 *
	 * @param id                nulo = chave do extrato ainda sem cadastro
	 * @param name              apelido ou, sem ele, o nome do extrato mais frequente
	 * @param aliases           nomes do extrato (uma so chave, se nao cadastrado)
	 * @param total             soma dos valores (negativo = saiu mais do que entrou)
	 * @param lastDate          ultima transacao; nula se nunca apareceu
	 * @param generic           agrega compras diferentes: nao pode ter categoria padrao
	 * @param mergeSuggestions  outros favorecidos com um nome que parece o mesmo cortado
	 * @param rules             regras que tem este favorecido como condicao, em ordem de
	 *                          prioridade, com quantas transacoes seguem cada uma
	 * @param descriptions      descricoes do extrato vistas neste favorecido (para a
	 *                          condicao "descricao" das regras)
	 */
	public record Entry(Long id, String name, String nickname, Long defaultCategoryId, boolean self,
			List<Alias> aliases, int transactionCount, BigDecimal total, LocalDate lastDate, boolean generic,
			List<Suggestion> mergeSuggestions, List<RuleView> rules, List<String> descriptions) {
	}

	/** @param originalName como o nome aparece no extrato (o mais frequente) */
	public record Alias(String key, String originalName, int transactionCount) {
	}

	/** Juntar com outro: {@code key} identifica o outro (qualquer nome do extrato dele). */
	public record Suggestion(String key, String name) {
	}

	public List<Entry> execute() {
		Classifier classifier = reclassifier.classifier();
		PayeeBook book = classifier.payees();
		Map<String, List<Transaction>> byKey = transactionRepository.findAll()
			.stream()
			.filter(t -> t.counterpartyKey() != null)
			.collect(Collectors.groupingBy(Transaction::counterpartyKey, LinkedHashMap::new, Collectors.toList()));

		List<Draft> drafts = new ArrayList<>();
		for (Payee payee : book.all()) {
			drafts.add(new Draft(payee, List.copyOf(payee.aliases())));
		}
		byKey.keySet()
			.stream()
			.filter(key -> book.byKey(key).isEmpty())
			.forEach(key -> drafts.add(new Draft(null, List.of(key))));

		return drafts.stream()
			.map(d -> d.toEntry(byKey, suggestionsFor(d, drafts, byKey), classifier))
			.sorted(Comparator.comparingInt(Entry::transactionCount).reversed().thenComparing(Entry::name))
			.toList();
	}

	private static List<Suggestion> suggestionsFor(Draft draft, List<Draft> all, Map<String, List<Transaction>> byKey) {
		List<Suggestion> result = new ArrayList<>();
		for (Draft other : all) {
			if (other == draft) {
				continue;
			}
			boolean looksSame = draft.keys().stream()
				.anyMatch(a -> other.keys().stream().anyMatch(b -> truncationOf(a, b) || truncationOf(b, a)));
			if (looksSame) {
				result.add(new Suggestion(other.keys().getFirst(), other.name(byKey)));
			}
		}
		return result;
	}

	/** {@code shorter} parece {@code longer} cortado pelo banco. */
	static boolean truncationOf(String shorter, String longer) {
		return shorter.length() >= MIN_PREFIX_TO_SUGGEST && shorter.length() < longer.length()
				&& longer.startsWith(shorter);
	}

	/** A transacao segue a regra: e dela que vem o nome, a categoria ou o extraordinario (o gravado). */
	static boolean follows(Classifier classifier, Transaction t, Rule rule) {
		Resolution r = t.resolution() != null ? t.resolution() : classifier.resolve(t);
		return rule.id().equals(r.followedRuleId()) || rule.id().equals(r.nameRuleId());
	}

	/** Favorecido cadastrado ou chave solta, antes de virar {@link Entry}. */
	private record Draft(Payee payee, List<String> keys) {

		String name(Map<String, List<Transaction>> byKey) {
			if (payee != null && payee.nickname() != null) {
				return payee.nickname();
			}
			return keys.stream()
				.flatMap(k -> byKey.getOrDefault(k, List.of()).stream())
				.collect(Collectors.groupingBy(Transaction::originalName, Collectors.counting()))
				.entrySet()
				.stream()
				.max(Map.Entry.comparingByValue())
				.map(Map.Entry::getKey)
				.orElse(keys.getFirst());
		}

		Entry toEntry(Map<String, List<Transaction>> byKey, List<Suggestion> suggestions, Classifier classifier) {
			List<Transaction> txs = keys.stream().flatMap(k -> byKey.getOrDefault(k, List.of()).stream()).toList();
			List<Alias> aliases = keys.stream().map(k -> {
				List<Transaction> own = byKey.getOrDefault(k, List.of());
				String original = own.stream()
					.collect(Collectors.groupingBy(Transaction::originalName, Collectors.counting()))
					.entrySet()
					.stream()
					.max(Map.Entry.comparingByValue())
					.map(Map.Entry::getKey)
					.orElse(k);
				return new Alias(k, original, own.size());
			}).toList();
			BigDecimal total = txs.stream().map(Transaction::amount).reduce(BigDecimal.ZERO, BigDecimal::add);
			LocalDate last = txs.stream().map(Transaction::date).max(Comparator.naturalOrder()).orElse(null);
			boolean generic = keys.stream().anyMatch(Counterparty::isGeneric);
			List<RuleView> rules = payee == null ? List.of()
					: classifier.rules()
						.stream()
						.filter(r -> payee.id().equals(r.payeeId()))
						.map(r -> RuleView.of(r, (int) txs.stream().filter(t -> follows(classifier, t, r)).count()))
						.toList();
			List<String> descriptions = txs.stream().map(Transaction::description).distinct().sorted().toList();
			return new Entry(payee == null ? null : payee.id(), name(byKey), payee == null ? null : payee.nickname(),
					payee == null ? null : payee.defaultCategoryId(), payee != null && payee.self(), aliases,
					txs.size(), total, last, generic, suggestions, rules, descriptions);
		}
	}
}
