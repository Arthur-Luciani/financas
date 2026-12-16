package dev.financas.classification.application.payee;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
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
import dev.financas.classification.application.rule.EditRulesUseCase;
import dev.financas.classification.application.rule.RuleRepository;
import dev.financas.classification.application.suggestion.DismissalRepository;
import dev.financas.classification.application.suggestion.SuggestionsUseCase;
import dev.financas.classification.application.tally.CounterpartyTally;
import dev.financas.classification.application.tally.TallyRepository;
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

	private final TallyRepository tallies;

	private final RuleRepository rules;

	private final EditRulesUseCase editRules;

	private final PayeeListRepository list;

	public ListPayeesUseCase(TransactionRepository transactions, Reclassifier reclassifier,
			DismissalRepository dismissals, Clock clock, CompanyNames companyNames, PayeeRepository payees,
			TallyRepository tallies, RuleRepository rules, EditRulesUseCase editRules, PayeeListRepository list) {
		this.list = list;
		this.rules = rules;
		this.editRules = editRules;
		this.payees = payees;
		this.tallies = tallies;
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
	private RuleHint ruleHint(RuleHints.Hint hint, String identity, Transaction sample, List<Transaction> window,
			Classifier classifier) {
		return RuleSuggestions.proposalFor(identity, sample, window, classifier, LocalDate.now(clock))
			.map(proposal -> new RuleHint(hint.signal(), SuggestionsUseCase.reason(hint), hint.signature(),
					Direction.of(Classifier.theFact(sample).orElseThrow()), proposal.amountMin(), proposal.amountMax(),
					proposal.accountId(), proposal.title()))
			.orElse(null);
	}

	/**
	 * As transações de uma identidade, pelos grupos dela ({@link CounterpartyTally}), na ordem da primeira de cada
	 * grupo: a contagem, a soma e as datas sem trazer as transações (#558, etapa 3).
	 */
	private static final class Own {

		final List<CounterpartyTally> tallies = new ArrayList<>();

		int size() {
			return tallies.stream().mapToInt(CounterpartyTally::count).sum();
		}

		BigDecimal total() {
			return tallies.stream().map(CounterpartyTally::total).reduce(Money.ZERO, BigDecimal::add);
		}

		@Nullable LocalDate first() {
			return tallies.stream().map(tally -> tally.first().date()).min(Comparator.naturalOrder()).orElse(null);
		}

		@Nullable LocalDate last() {
			return tallies.stream().map(tally -> tally.latest().date()).max(Comparator.naturalOrder()).orElse(null);
		}

		/** As contas dos fatos das de um fato só: nenhuma serve de destino do favorecido. */
		List<Long> factAccountIds() {
			return CounterpartyTally.factAccountIds(tallies);
		}

		/**
		 * A transação que dá o motivo e a regra proposta: a pendente mais recente; sem pendente, a mais recente de
		 * um fato só. Nula se nenhuma.
		 */
		CounterpartyTally.@Nullable At sample() {
			Optional<CounterpartyTally.At> pending = tallies.stream()
				.map(CounterpartyTally::latestPending)
				.filter(Objects::nonNull)
				.max(Comparator.naturalOrder());
			return pending.or(() -> tallies.stream()
				.filter(tally -> tally.factAccountId() != null)
				.map(CounterpartyTally::latest)
				.max(Comparator.naturalOrder())).orElse(null);
		}
	}

	/** O filtro da lista de Favorecidos. */
	public enum Filter {
		ALL, WITH_RULE, NO_RULE, MERGE
	}

	/** Um favorecido da página, com as regras dele na ordem em que valem. */
	public record Item(Entry entry, List<EditRulesUseCase.Entry> rules) {
	}

	/** As regras sem favorecido: as primeiras e quantas há, para a lista de Regras. */
	public record General(List<EditRulesUseCase.Entry> items, int total) {
	}

	/**
	 * Uma página dos favorecidos.
	 *
	 * @param total      quantos há com o filtro e a busca
	 * @param offset     onde a página começa (a que tem o {@code focus}, quando ele é pedido)
	 * @param mergeCount quantos têm sugestão de juntar, para o chip
	 * @param general    as regras gerais, quando a lista as mostra
	 */
	public record Page(List<Item> items, int total, int offset, int mergeCount, General general) {
	}

	private static final int GENERAL_LIMIT = 50;

	private static final int REGISTRY_BATCH = 200;

	/**
	 * Uma página da lista (#574, etapa 2; ADR-0055): a ordem, a busca, o filtro e a página saem do SQL pela resolução
	 * gravada ({@link PayeeListRepository#page}), e só os itens da página são montados: os agregados, a janela das dicas
	 * de regra, as fichas e as regras deles. As sugestões de juntar ainda comparam todos os nomes com todos (a etapa 3
	 * as passa para consulta). As regras gerais (as primeiras) vêm à parte, com Todos e Com regra.
	 *
	 * @param focus o favorecido que a página precisa conter (a URL {@code ?favorecido=}); nulo, a de {@code offset}
	 */
	@Transactional(readOnly = true)
	public Page execute(String query, Filter filter, int limit, int offset, Long focus) {
		String q = query == null ? "" : query.strip().toLowerCase(Locale.ROOT);
		Map<Long, Payee> registered = registry();
		Merges merges = merges(registered);
		PayeeListRepository.Slice slice = list.page(
				new PayeeListRepository.Query(q, filter, filter == Filter.MERGE ? merges.withSuggestion() : List.of()),
				limit, offset, focus);
		List<Draft> page = slice.items().stream().map(identity -> Draft.of(identity, registered)).toList();
		List<Entry> entries = entries(page, merges);
		List<Long> ids = entries.stream().map(Entry::id).filter(Objects::nonNull).toList();
		List<Rule> ofPayees = rules.findByPayees(ids);
		boolean withGeneral = filter == Filter.ALL || filter == Filter.WITH_RULE;
		List<Rule> generalRules = withGeneral ? rules.findGeneral(GENERAL_LIMIT) : List.of();
		// as dos favorecidos e as gerais como na tela de uma vez: o uso das regras é lido uma vez só (#565, etapa 8)
		List<Rule> shownRules = new ArrayList<>(ofPayees);
		shownRules.addAll(generalRules);
		List<EditRulesUseCase.Entry> ruleEntries = editRules.entries(shownRules);
		Map<Long, List<EditRulesUseCase.Entry>> byPayee = new HashMap<>();
		ruleEntries.subList(0, ofPayees.size()).forEach(
				entry -> byPayee.computeIfAbsent(entry.rule().when().payeeId(), k -> new ArrayList<>()).add(entry));
		byPayee.values().forEach(rulesOf -> rulesOf.sort(Comparator.comparingInt(EditRulesUseCase.Entry::position)));
		List<Item> items = entries.stream()
			.map(e -> new Item(e, e.id() == null ? List.of() : byPayee.getOrDefault(e.id(), List.of())))
			.toList();
		General general = new General(List.of(), 0);
		if (withGeneral) {
			List<EditRulesUseCase.Entry> first = List.copyOf(ruleEntries.subList(ofPayees.size(), ruleEntries.size()));
			boolean shown = !first.isEmpty() && (q.isEmpty()
					|| first.stream().anyMatch(entry -> entry.label().toLowerCase(Locale.ROOT).contains(q)));
			if (shown) {
				general = new General(first, rules.countGeneral());
			}
		}
		return new Page(items, slice.total(), slice.offset(), merges.withSuggestion().size(), general);
	}

	/**
	 * O cadastro inteiro, em lotes de tamanho fixo: as sugestões de juntar comparam todos os nomes (a etapa 3 da #574
	 * tira esta leitura).
	 */
	private Map<Long, Payee> registry() {
		Map<Long, Payee> registered = new LinkedHashMap<>();
		for (List<Payee> lot = payees.findAfter(0, REGISTRY_BATCH); !lot.isEmpty();
				lot = payees.findAfter(lot.getLast().id(), REGISTRY_BATCH)) {
			lot.forEach(payee -> registered.put(payee.id(), payee));
		}
		return registered;
	}

	/** Um item da lista: o favorecido cadastrado ou o nome sem cadastro (a chave). */
	private record Draft(Payee payee, String key) {

		static Draft of(PayeeListRepository.Identity identity, Map<Long, Payee> registered) {
			return identity.payeeId() == null ? new Draft(null, identity.key())
					: new Draft(Objects.requireNonNull(registered.get(identity.payeeId())), null);
		}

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
					: payee.identifiers().stream().flatMap(i -> i.companyBase().stream()).collect(Collectors.toSet());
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

		PayeeListRepository.Identity listed() {
			return payee == null ? PayeeListRepository.Identity.key(key) : PayeeListRepository.Identity.payee(payee.id());
		}
	}

	/** Um par candidato a juntar: o outro, se pelo mesmo CNPJ base, e a assinatura do par. */
	private record Candidate(Draft other, boolean sameCompany, String signature) {
	}

	/**
	 * As sugestões de juntar de todos (as não dispensadas), pela identidade.
	 *
	 * @param withSuggestion quem tem ao menos uma, na ordem do cadastro e depois dos nomes sem cadastro
	 */
	private record Merges(Map<String, List<Candidate>> byIdentity, List<PayeeListRepository.Identity> withSuggestion) {
	}

	/**
	 * Compara cada nome com todos os outros (os cadastrados e os vistos sem cadastro): o nome cortado ou o mesmo CNPJ
	 * base. A etapa 3 da #574 passa isto para consulta por índice.
	 */
	private Merges merges(Map<Long, Payee> registered) {
		List<Draft> drafts = new ArrayList<>();
		registered.values().forEach(payee -> drafts.add(new Draft(payee, null)));
		list.unregisteredKeys().forEach(key -> drafts.add(new Draft(null, key)));
		// os pares candidatos de cada um, antes de saber quais foram dispensados: só as assinaturas deles se consultam
		Map<String, List<Candidate>> candidates = new LinkedHashMap<>();
		Set<String> signatures = new LinkedHashSet<>();
		for (Draft draft : drafts) {
			List<Candidate> mine = new ArrayList<>();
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
				if (sameCompany || cutName) {
					String signature = mergeSignature(draft.identity(), other.identity());
					mine.add(new Candidate(other, sameCompany, signature));
					signatures.add(signature);
				}
			}
			candidates.put(draft.identity(), mine);
		}
		Set<String> dismissed = signatures.isEmpty() ? Set.of()
				: dismissals.find(DismissalRepository.Kind.MERGE, signatures);
		Map<String, List<Candidate>> kept = new LinkedHashMap<>();
		List<PayeeListRepository.Identity> withSuggestion = new ArrayList<>();
		for (Draft draft : drafts) {
			List<Candidate> mine = candidates.get(draft.identity())
				.stream()
				.filter(candidate -> !dismissed.contains(candidate.signature()))
				.toList();
			kept.put(draft.identity(), mine);
			if (!mine.isEmpty()) {
				withSuggestion.add(draft.listed());
			}
		}
		return new Merges(kept, withSuggestion);
	}

	/**
	 * Os itens da página montados, na ordem dela: os agregados deles e dos que as sugestões de juntar citam, a janela
	 * das dicas de regra só de quem pode pedir regra, e o classificador e as fichas só deles.
	 */
	private List<Entry> entries(List<Draft> page, Merges merges) {
		Map<String, Draft> involved = new LinkedHashMap<>();
		page.forEach(draft -> involved.put(draft.identity(), draft));
		page.forEach(draft -> merges.byIdentity()
			.getOrDefault(draft.identity(), List.of())
			.forEach(candidate -> involved.putIfAbsent(candidate.other().identity(), candidate.other())));
		List<Long> payeeIds = involved.values().stream().filter(d -> d.payee() != null).map(d -> d.payee().id()).toList();
		Map<String, Own> byIdentity = new LinkedHashMap<>();
		tallies.byIdentity(payeeIds,
				involved.values().stream().filter(d -> d.payee() == null).map(Draft::key).toList())
			.forEach((identity, groups) -> byIdentity.computeIfAbsent(identity, k -> new Own()).tallies.addAll(groups));
		LocalDate today = LocalDate.now(clock);
		// as dicas de regra só olham a janela (RuleHints.inWindow), e só de quem tem escolhas à mão bastantes nela
		List<Long> windowIds = list.windowOf(page.stream().map(Draft::listed).toList(), RuleHints.windowStart(today),
				today, RuleHints.MIN_MANUAL);
		List<Transaction> window = windowIds.isEmpty() ? List.of() : transactions.findByIds(windowIds);
		List<ReportedCounterparty> reported = byIdentity.values()
			.stream()
			.flatMap(own -> own.tallies.stream())
			.map(CounterpartyTally::counterparty)
			.filter(Objects::nonNull)
			.distinct()
			.toList();
		// a identidade da amostra é a do grupo dela: as contrapartes bastam para o classificador
		Classifier classifier = reclassifier.classifierFor(window, Also.payees(payeeIds), reported);
		// os descartes do "pede regra" das identidades da janela, pelo começo da assinatura (#558, etapa 4)
		List<String> hintPrefixes = window.stream()
			.map(classifier::identityOf)
			.filter(Objects::nonNull)
			.distinct()
			.map(identity -> "NEEDS_RULE:" + identity + ":")
			.toList();
		Map<String, RuleHints.Hint> hints = hintPrefixes.isEmpty() ? Map.of()
				: RuleHints.all(window, classifier, today,
						dismissals.findStartingWith(DismissalRepository.Kind.RULE, hintPrefixes));
		Map<String, CounterpartyTally.At> samples = new LinkedHashMap<>();
		hints.keySet().forEach(identity -> Optional.ofNullable(byIdentity.get(identity))
			.map(Own::sample)
			.ifPresent(at -> samples.put(identity, at)));
		Map<Long, Transaction> sampled = new LinkedHashMap<>();
		if (!samples.isEmpty()) {
			transactions.findByIds(samples.values().stream().map(CounterpartyTally.At::id).toList())
				.forEach(tx -> sampled.put(tx.id(), tx));
		}
		Set<String> cnpjs = Candidates.cnpjs(
				involved.values().stream().map(Draft::payee).filter(Objects::nonNull).toList(), List.of());
		cnpjs.addAll(Candidates.documents(reported));
		CompanyNames.Names names = companyNames.load(cnpjs);
		List<Entry> entries = new ArrayList<>();
		for (Draft draft : page) {
			Own own = byIdentity.getOrDefault(draft.identity(), new Own());
			Transaction sample = Optional.ofNullable(samples.get(draft.identity()))
				.map(at -> sampled.get(at.id()))
				.orElse(null);
			RuleHint ruleHint = Optional.ofNullable(hints.get(draft.identity()))
				.filter(h -> sample != null)
				.map(h -> ruleHint(h, draft.identity(), sample, window, classifier))
				.orElse(null);
			List<MergeSuggestion> suggestions = new ArrayList<>();
			for (Candidate candidate : merges.byIdentity().getOrDefault(draft.identity(), List.of())) {
				Draft other = candidate.other();
				Own theirs = byIdentity.getOrDefault(other.identity(), new Own());
				suggestions.add(new MergeSuggestion(other.payee() == null ? null : other.payee().id(),
						other.payee() == null ? other.key() : classifier.shownName(other.payee()),
						candidate.sameCompany() ? MergeSuggestion.Reason.SAME_COMPANY
								: MergeSuggestion.Reason.TRUNCATED_NAME,
						candidate.signature(), other.payee() == null ? null : other.completeCnpj(), theirs.size(),
						theirs.first(), theirs.last()));
			}
			entries.add(entry(draft, own, suggestions, ruleHint, classifier, names));
		}
		return entries;
	}

	/** Um item montado: o nome mostrado, as contagens, as regras e a ficha, como a tela sempre os mostrou. */
	private static Entry entry(Draft draft, Own own, List<MergeSuggestion> suggestions, RuleHint ruleHint,
			Classifier classifier, CompanyNames.Names names) {
		BigDecimal total = own.total();
		LocalDate first = own.first();
		LocalDate last = own.last();
		List<Long> factAccountIds = own.factAccountIds();
		Payee payee = draft.payee();
		if (payee == null) {
			PayeeNames.Shown unregistered = PayeeNames.of(null, reportedCounterparty(own), names.byCnpj())
				.orElseGet(() -> new PayeeNames.Shown(DisplayNames.of(reportedName(own, draft.key())),
						PayeeNameSource.REPORTED));
			String reportedCnpj = Optional.ofNullable(reportedCounterparty(own))
				.map(c -> ReportedCounterparty.completeCnpj(c.document()))
				.orElse(null);
			Company reportedCompany = reportedCnpj == null ? null : names.companies().get(reportedCnpj);
			return new Entry(null, unregistered.name(), unregistered.source(), null,
					List.of(new IdentifierCount(PayeeIdentifier.Kind.NAME, draft.key(), own.size())), own.size(), total,
					first, last, suggestions, List.of(), factAccountIds, null, null, ruleHint,
					reportedCompany == null ? null : CompanyCard.of(reportedCompany));
		}
		List<Long> ruleIds = classifier.rules()
			.stream()
			.filter(rule -> Objects.equals(rule.when().payeeId(), payee.id()))
			.map(Rule::id)
			.toList();
		PayeeNames.Shown shown = PayeeNames.of(payee, reportedCounterparty(own), names.byCnpj())
			.orElseGet(() -> new PayeeNames.Shown(payee.label(), PayeeNameSource.REPORTED));
		return new Entry(payee.id(), shown.name(), shown.source(), payee.nickname(), identifierCounts(payee, own),
				own.size(), total, first, last, suggestions, ruleIds, factAccountIds,
				payee.stamp() == null ? null : payee.stamp().createdAt(),
				EditPayeesUseCase.later(payee, PayeeRules.lastChange(classifier.rules(), payee.id()).orElse(null)),
				ruleHint, names.companyOf(payee).map(CompanyCard::of).orElse(null));
	}

	/** Cada identificador do favorecido com quantas das transações dele o trouxeram. */
	private static List<IdentifierCount> identifierCounts(Payee payee, Own own) {
		Map<PayeeIdentifier, Integer> counts = new LinkedHashMap<>();
		payee.identifiers().forEach(identifier -> counts.put(identifier, 0));
		for (CounterpartyTally tally : own.tallies) {
			for (PayeeIdentifier identifier : PayeeIdentifier.of(tally.counterparty())) {
				counts.computeIfPresent(identifier, (k, n) -> n + tally.count());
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
	private static ReportedCounterparty reportedCounterparty(Own own) {
		return own.tallies.stream()
			.map(CounterpartyTally::counterparty)
			.filter(c -> c != null && c.name() != null && !c.name().isBlank())
			.findFirst()
			.orElse(null);
	}

	/** O nome como a fonte o informou (o primeiro visto); a chave, se nenhum. */
	private static String reportedName(Own own, String key) {
		return own.tallies.stream()
			.map(CounterpartyTally::counterparty)
			.filter(Objects::nonNull)
			.map(ReportedCounterparty::name)
			.filter(Objects::nonNull)
			.findFirst()
			.orElse(key)
			.strip();
	}
}
