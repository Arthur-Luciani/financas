package dev.financas.classification.application.payee;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import dev.financas.classification.application.Also;
import dev.financas.classification.application.Reclassifier;
import dev.financas.classification.application.company.CompanyNames;
import dev.financas.classification.application.suggestion.DismissalRepository;
import dev.financas.classification.application.suggestion.SuggestionsUseCase;
import dev.financas.classification.domain.classifier.Candidates;
import dev.financas.classification.domain.classifier.Classifier;
import dev.financas.classification.domain.company.Company;
import dev.financas.classification.domain.payee.CounterpartyNames;
import dev.financas.classification.domain.payee.DisplayNames;
import dev.financas.classification.domain.payee.Payee;
import dev.financas.classification.domain.payee.PayeeIdentifier;
import dev.financas.classification.domain.payee.PayeeNameSource;
import dev.financas.classification.domain.payee.PayeeNames;
import dev.financas.classification.domain.rule.Direction;
import dev.financas.classification.domain.rule.PayeeRules;
import dev.financas.classification.domain.rule.Rule;
import dev.financas.classification.domain.suggestion.RuleHints;
import dev.financas.classification.domain.suggestion.RuleSuggestions;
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

	private final DismissalRepository dismissals;

	private final Clock clock;

	private final CompanyNames companyNames;

	private final PayeeRepository payees;

	public ListPayeesUseCase(TransactionRepository transactions, Reclassifier reclassifier,
			DismissalRepository dismissals, Clock clock, CompanyNames companyNames, PayeeRepository payees) {
		this.payees = payees;
		this.transactions = transactions;
		this.reclassifier = reclassifier;
		this.dismissals = dismissals;
		this.clock = clock;
		this.companyNames = companyNames;
	}

	/**
	 * Um favorecido na lista.
	 *
	 * @param id               nulo = nome visto ainda sem cadastro
	 * @param name             o apelido, o nome ou o primeiro identificador
	 * @param total            soma dos fatos, no sinal do livro (negativo = saiu mais do que entrou)
	 * @param lastDate         a última transação; nula se nenhuma
	 * @param nameSource       de onde vem o {@code name} (apelido, nome do CNPJ ou o que o banco informou, ADR-0046)
	 * @param mergeSuggestions outros com um nome que parece este cortado ou do mesmo CNPJ base
	 * @param ruleIds          as regras que têm este favorecido como condição, em ordem
	 * @param factAccountIds   as contas onde estão as transações dele, que não servem de destino
	 * @param createdAt        quando foi cadastrado; nulo no nome sem cadastro ou cadastrado antes das datas
	 * @param updatedAt        quando o que ele decide mudou pela última vez; nulo se nunca, depois das datas
	 * @param ruleHint         por que ele pede uma regra (ADR-0039); nulo se não pede ou se não há base para a regra
	 * @param identifiers      como ele chega do banco, com quantas transações vieram por cada identificador
	 * @param firstDate        a primeira transação; nula se nenhuma
	 * @param company          a ficha da empresa (ADR-0041, ADR-0046); nula sem resposta guardada do CNPJ
	 */
	public record Entry(Long id, String name, PayeeNameSource nameSource, String nickname, List<IdentifierCount> identifiers, int transactionCount, BigDecimal total, LocalDate firstDate, LocalDate lastDate,
			List<MergeSuggestion> mergeSuggestions, List<Long> ruleIds, List<Long> factAccountIds, Instant createdAt,
			Instant updatedAt, RuleHint ruleHint, @Nullable CompanyCard company) {
	}

	/** Um identificador do favorecido e quantas transações dele chegaram por ele. */
	public record IdentifierCount(PayeeIdentifier.Kind kind, String value, int transactionCount) {
	}

	/**
	 * O que o cadastro público diz da empresa dele (ADR-0046, item 5).
	 *
	 * @param activity o ramo (a descrição do CNAE); nulo se a resposta não o trouxe
	 */
	public record CompanyCard(String cnpj, String legalName, @Nullable String tradeName, @Nullable String activity) {

		static CompanyCard of(Company company) {
			return new CompanyCard(company.cnpj(), DisplayNames.of(company.legalName()), company.tradeName() == null ? null : DisplayNames.of(company.tradeName()),
					company.activity());
		}
	}

	/**
	 * O motivo de pedir regra: o sinal, a frase inteira, a assinatura de "Não sugerir" e a regra proposta (ADR-0039,
	 * item 3; ADR-0040), calculada com a transação aberta mais recente dele (ou, sem aberta, a mais recente da
	 * janela). Os campos da regra continuam anuláveis no contrato, mas hoje vêm sempre: sem regra com base, não há
	 * motivo.
	 *
	 * @param direction o sentido da transação usada na proposta
	 * @param amountMin a faixa de valor da regra proposta
	 * @param accountId a categoria do grupo de escolhas à mão em que o valor cai
	 * @param title     o nome mais usado no grupo
	 */
	public record RuleHint(RuleHints.Signal signal, String text, String signature, @Nullable Direction direction,
			@Nullable BigDecimal amountMin, @Nullable BigDecimal amountMax, @Nullable Long accountId,
			@Nullable String title) {
	}

	/**
	 * Juntar com outro: o favorecido ({@code payeeId}) ou o nome sem cadastro ({@code name}).
	 *
	 * @param signature        a assinatura do par, para o "São diferentes"
	 * @param cnpj             o CNPJ do outro, quando ele tem um completo
	 * @param transactionCount quantas transações o outro tem
	 * @param firstDate        a primeira do outro; nula se nenhuma
	 * @param lastDate         a última do outro; nula se nenhuma
	 */
	public record MergeSuggestion(@Nullable Long payeeId, String name, Reason reason, String signature,
			@Nullable String cnpj, int transactionCount, @Nullable LocalDate firstDate, @Nullable LocalDate lastDate) {

		/** Por que parece o mesmo: o nome cortado pelo banco ou o mesmo CNPJ base (ADR-0041, item 5). */
		public enum Reason {
			TRUNCATED_NAME, SAME_COMPANY
		}
	}

	/**
	 * O motivo e a regra proposta a partir da transação mais recente do favorecido (a pendente, se houver); sem base
	 * para a regra (ADR-0040), o favorecido não pede regra.
	 */
	private RuleHint ruleHint(RuleHints.Hint hint, String identity, List<Transaction> own, List<Transaction> all,
			Classifier classifier) {
		Comparator<Transaction> latest = Comparator.comparing(Transaction::date).thenComparing(Transaction::id);
		Optional<Transaction> sample = own.stream()
			.filter(Transaction::isPending)
			.max(latest)
			.or(() -> own.stream().filter(tx -> Classifier.theFact(tx).isPresent()).max(latest));
		return sample.flatMap(tx -> RuleSuggestions.proposalFor(identity, tx, all, classifier, LocalDate.now(clock))
			.map(proposal -> new RuleHint(hint.signal(), SuggestionsUseCase.reason(hint), hint.signature(),
					Direction.of(Classifier.theFact(tx).orElseThrow()), proposal.amountMin(), proposal.amountMax(),
					proposal.accountId(), proposal.title())))
			.orElse(null);
	}

	public List<Entry> execute() {
		List<Transaction> all = transactions.findAll();
		List<Payee> registered = payees.findAll();
		Classifier classifier = reclassifier.classifierFor(all, Also.payees(registered.stream().map(Payee::id).toList()));
		Map<String, List<Transaction>> byIdentity = new LinkedHashMap<>();
		for (Transaction tx : all) {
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

			// os CNPJ base dos documentos dele; o rascunho sem cadastro não tem documento
			Set<String> companyBases() {
				return payee == null ? Set.of()
						: payee.identifiers()
							.stream()
							.flatMap(i -> i.companyBase().stream())
							.collect(Collectors.toSet());
			}

			// o primeiro CNPJ completo dele; o rascunho sem cadastro não tem documento
			String completeCnpj() {
				return payee == null ? null
						: payee.identifiers()
							.stream()
							.filter(i -> i.companyBase().isPresent())
							.map(PayeeIdentifier::value)
							.findFirst()
							.orElse(null);
			}

			String identity() {
				return payee == null ? "key:" + key : "payee:" + payee.id();
			}
		}
		List<Draft> drafts = new ArrayList<>();
		registered.forEach(payee -> drafts.add(new Draft(payee, null)));
		byIdentity.keySet()
			.stream()
			.filter(identity -> identity.startsWith("key:"))
			.forEach(identity -> drafts.add(new Draft(null, identity.substring(4))));

		Map<String, RuleHints.Hint> hints = RuleHints.all(all, classifier, LocalDate.now(clock),
				dismissals.findAll(DismissalRepository.Kind.RULE));
		CompanyNames.Names names = companyNames.load(Candidates.cnpjs(registered, all));
		Set<String> dismissedMerges = dismissals.findAll(DismissalRepository.Kind.MERGE);
		List<Entry> entries = new ArrayList<>();
		for (Draft draft : drafts) {
			List<Transaction> own = byIdentity.getOrDefault(draft.identity(), List.of());
			RuleHint ruleHint = Optional.ofNullable(hints.get(draft.identity()))
				.map(h -> ruleHint(h, draft.identity(), own, all, classifier))
				.orElse(null);
			List<MergeSuggestion> suggestions = new ArrayList<>();
			for (Draft other : drafts) {
				// o próprio rascunho fica de fora da comparação
				@SuppressWarnings("ReferenceEquality")
				boolean itself = other == draft;
				if (itself) {
					continue;
				}
				// os dois motivos ao mesmo tempo: vale o CNPJ, que é dado e não adivinhação
				boolean sameCompany = !Collections.disjoint(draft.companyBases(), other.companyBases());
				boolean cutName = draft.names()
					.stream()
					.anyMatch(a -> other.names()
						.stream()
						.anyMatch(b -> CounterpartyNames.truncationOf(a, b) || CounterpartyNames.truncationOf(b, a)));
				String signature = mergeSignature(draft.identity(), other.identity());
				if ((sameCompany || cutName) && !dismissedMerges.contains(signature)) {
					List<Transaction> theirs = byIdentity.getOrDefault(other.identity(), List.of());
					suggestions.add(new MergeSuggestion(other.payee() == null ? null : other.payee().id(),
							other.payee() == null ? other.key() : classifier.shownName(other.payee()),
							sameCompany ? MergeSuggestion.Reason.SAME_COMPANY : MergeSuggestion.Reason.TRUNCATED_NAME,
							signature, other.payee() == null ? null : other.completeCnpj(), theirs.size(),
							theirs.stream().map(Transaction::date).min(Comparator.naturalOrder()).orElse(null),
							theirs.stream().map(Transaction::date).max(Comparator.naturalOrder()).orElse(null)));
				}
			}
			BigDecimal total = own.stream().map(Transaction::factsTotal).reduce(Money.ZERO, BigDecimal::add);
			LocalDate first = own.stream().map(Transaction::date).min(Comparator.naturalOrder()).orElse(null);
			LocalDate last = own.stream().map(Transaction::date).max(Comparator.naturalOrder()).orElse(null);
			List<Long> factAccountIds = EditPayeesUseCase.factAccountIds(own);
			Payee payee = draft.payee();
			if (payee == null) {
				PayeeNames.Shown unregistered = PayeeNames.of(null, reportedCounterparty(own), names.byCnpj())
					.orElseGet(() -> new PayeeNames.Shown(DisplayNames.of(reportedName(own, draft.key())),
							PayeeNameSource.REPORTED));
				String reportedCnpj = Optional.ofNullable(reportedCounterparty(own))
					.map(c -> ReportedCounterparty.completeCnpj(c.document()))
					.orElse(null);
				Company reportedCompany = reportedCnpj == null ? null : names.companies().get(reportedCnpj);
				entries.add(new Entry(null, unregistered.name(), unregistered.source(), null,
						List.of(new IdentifierCount(PayeeIdentifier.Kind.NAME, draft.key(), own.size())),
						own.size(), total, first, last, suggestions, List.of(), factAccountIds, null, null, ruleHint,
						reportedCompany == null ? null : CompanyCard.of(reportedCompany)));
			}
			else {
				List<Long> ruleIds = classifier.rules()
					.stream()
					.filter(rule -> Objects.equals(rule.when().payeeId(), payee.id()))
					.map(Rule::id)
					.toList();
				PayeeNames.Shown shown = PayeeNames.of(payee, reportedCounterparty(own), names.byCnpj())
					.orElseGet(() -> new PayeeNames.Shown(payee.label(), PayeeNameSource.REPORTED));
				entries.add(new Entry(payee.id(), shown.name(), shown.source(), payee.nickname(),
						identifierCounts(payee, own), own.size(), total, first, last,
						suggestions, ruleIds, factAccountIds, payee.stamp() == null ? null : payee.stamp().createdAt(),
						EditPayeesUseCase.later(payee, PayeeRules.lastChange(classifier.rules(), payee.id()).orElse(null)), ruleHint,
						names.companyOf(payee).map(CompanyCard::of).orElse(null)));
			}
		}
		entries.sort(Comparator.comparingInt(Entry::transactionCount).reversed().thenComparing(Entry::name));
		return entries;
	}

	/** Cada identificador do favorecido com quantas das transações dele o trouxeram. */
	private static List<IdentifierCount> identifierCounts(Payee payee, List<Transaction> own) {
		Map<PayeeIdentifier, Integer> counts = new LinkedHashMap<>();
		payee.identifiers().forEach(identifier -> counts.put(identifier, 0));
		for (Transaction tx : own) {
			ReportedCounterparty reported = tx.facts().getFirst().counterparty();
			for (PayeeIdentifier identifier : PayeeIdentifier.of(reported)) {
				counts.computeIfPresent(identifier, (k, n) -> n + 1);
			}
		}
		return counts.entrySet().stream().map(e -> new IdentifierCount(e.getKey().kind(), e.getKey().value(), e.getValue())).toList();
	}

	/** A assinatura do par, igual nos dois sentidos: "São diferentes" vale para os dois lados. */
	static String mergeSignature(String identity, String other) {
		return identity.compareTo(other) <= 0 ? "MERGE:" + identity + "|" + other : "MERGE:" + other + "|" + identity;
	}

	/** Dispensa a sugestão de juntar ("São diferentes"); é preferência de tela, fora do histórico. */
	@Transactional
	public void dismissMerge(String signature) {
		dismissals.add(DismissalRepository.Kind.MERGE, signature);
	}

	/** A primeira contraparte informada com nome entre as transações; nula se nenhuma. */
	private static ReportedCounterparty reportedCounterparty(List<Transaction> own) {
		return own.stream()
			.map(tx -> tx.facts().getFirst().counterparty())
			.filter(c -> c != null && c.name() != null && !c.name().isBlank())
			.findFirst()
			.orElse(null);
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
