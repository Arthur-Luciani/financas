package dev.financas.classification.application.payee;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

import dev.financas.classification.application.Reclassifier;
import dev.financas.classification.domain.classifier.Classifier;
import dev.financas.classification.domain.payee.CounterpartyNames;
import dev.financas.classification.domain.payee.DisplayNames;
import dev.financas.classification.domain.payee.Payee;
import dev.financas.classification.domain.payee.PayeeIdentifier;
import dev.financas.classification.domain.rule.PayeeRules;
import dev.financas.classification.domain.rule.Rule;
import dev.financas.ledger.application.transaction.TransactionRepository;
import dev.financas.ledger.domain.Money;
import dev.financas.ledger.domain.transaction.ReportedCounterparty;
import dev.financas.ledger.domain.transaction.Transaction;

/**
 * A tela Favorecidos: os cadastrados e os nomes vistos ainda sem cadastro, com o movimento de cada um
 * e as sugestões de juntar nomes cortados (o Pix via Open Finance corta em 25 caracteres).
 */
@Component
public class ListPayeesUseCase {

	private final TransactionRepository transactions;

	private final Reclassifier reclassifier;

	public ListPayeesUseCase(TransactionRepository transactions, Reclassifier reclassifier) {
		this.transactions = transactions;
		this.reclassifier = reclassifier;
	}

	/**
	 * Um favorecido na lista.
	 *
	 * @param id               nulo = nome visto ainda sem cadastro
	 * @param name             o apelido, o nome ou o primeiro identificador
	 * @param total            soma dos fatos, no sinal do livro (negativo = saiu mais do que entrou)
	 * @param lastDate         a última transação; nula se nenhuma
	 * @param mergeSuggestions outros com um nome que parece este cortado
	 * @param ruleIds          as regras que têm este favorecido como condição, em ordem
	 * @param defaultAccountId a conta mostrada: a da regra dele sem direção ou, sem ela, a das duas de direção
	 *                         quando é a mesma ({@code PayeeRules.shownAccount}); nula se não tem
	 * @param factAccountIds   as contas onde estão as transações dele, que não servem de destino
	 * @param createdAt        quando foi cadastrado; nulo no nome sem cadastro ou cadastrado antes das datas
	 * @param updatedAt        quando o que ele decide mudou pela última vez; nulo se nunca, depois das datas
	 */
	public record Entry(Long id, String name, String nickname, Long defaultAccountId,
			List<PayeeIdentifier> identifiers, int transactionCount, BigDecimal total, LocalDate lastDate,
			List<MergeSuggestion> mergeSuggestions, List<Long> ruleIds, List<Long> factAccountIds, Instant createdAt,
			Instant updatedAt) {
	}

	/** Juntar com outro: o favorecido ({@code payeeId}) ou o nome sem cadastro ({@code name}). */
	public record MergeSuggestion(@Nullable Long payeeId, String name) {
	}

	public List<Entry> execute() {
		Classifier classifier = reclassifier.classifier();
		Map<String, List<Transaction>> byIdentity = new LinkedHashMap<>();
		for (Transaction tx : transactions.findAll()) {
			String identity = classifier.identityOf(tx);
			if (identity != null) {
				byIdentity.computeIfAbsent(identity, k -> new ArrayList<>()).add(tx);
			}
		}
		record Draft(Payee payee, String key) {

			List<String> names() {
				return payee == null ? List.of(key)
						: payee.identifiers()
							.stream()
							.filter(i -> i.kind() == PayeeIdentifier.Kind.NAME)
							.map(PayeeIdentifier::value)
							.toList();
			}

			String identity() {
				return payee == null ? "key:" + key : "payee:" + payee.id();
			}
		}
		List<Draft> drafts = new ArrayList<>();
		classifier.payees().all().forEach(payee -> drafts.add(new Draft(payee, null)));
		byIdentity.keySet()
			.stream()
			.filter(identity -> identity.startsWith("key:"))
			.forEach(identity -> drafts.add(new Draft(null, identity.substring(4))));

		List<Entry> entries = new ArrayList<>();
		for (Draft draft : drafts) {
			List<Transaction> own = byIdentity.getOrDefault(draft.identity(), List.of());
			List<MergeSuggestion> suggestions = new ArrayList<>();
			for (Draft other : drafts) {
				// o próprio rascunho fica de fora da comparação
				@SuppressWarnings("ReferenceEquality")
				boolean itself = other == draft;
				boolean looksSame = !itself && draft.names()
					.stream()
					.anyMatch(a -> other.names()
						.stream()
						.anyMatch(b -> CounterpartyNames.truncationOf(a, b) || CounterpartyNames.truncationOf(b, a)));
				if (looksSame) {
					suggestions.add(new MergeSuggestion(other.payee() == null ? null : other.payee().id(),
							other.payee() == null ? other.key() : other.payee().label()));
				}
			}
			BigDecimal total = own.stream().map(Transaction::factsTotal).reduce(Money.ZERO, BigDecimal::add);
			LocalDate last = own.stream().map(Transaction::date).max(Comparator.naturalOrder()).orElse(null);
			List<Long> factAccountIds = EditPayeesUseCase.factAccountIds(own);
			Payee payee = draft.payee();
			if (payee == null) {
				entries.add(new Entry(null, DisplayNames.of(reportedName(own, draft.key())), null, null,
						List.of(PayeeIdentifier.name(draft.key())),
						own.size(), total, last, suggestions, List.of(), factAccountIds, null, null));
			}
			else {
				List<Long> ruleIds = classifier.rules()
					.stream()
					.filter(rule -> Objects.equals(rule.when().payeeId(), payee.id()))
					.map(Rule::id)
					.toList();
				entries.add(new Entry(payee.id(), payee.label(), payee.nickname(),
						PayeeRules.shownAccount(classifier.rules(), payee.id()).orElse(null), List.copyOf(payee.identifiers()), own.size(), total, last,
						suggestions, ruleIds, factAccountIds, payee.stamp() == null ? null : payee.stamp().createdAt(),
						EditPayeesUseCase.later(payee, PayeeRules.lastChange(classifier.rules(), payee.id()).orElse(null))));
			}
		}
		entries.sort(Comparator.comparingInt(Entry::transactionCount).reversed().thenComparing(Entry::name));
		return entries;
	}

	/** O nome como a fonte o informou (o primeiro visto); a chave, se nenhum. */
	private static String reportedName(List<Transaction> own, String key) {
		return own.stream()
			.map(tx -> tx.facts().getFirst().counterparty())
			.filter(Objects::nonNull)
			.map(ReportedCounterparty::name)
			.filter(Objects::nonNull)
			.findFirst()
			.orElse(key)
			.strip();
	}
}
