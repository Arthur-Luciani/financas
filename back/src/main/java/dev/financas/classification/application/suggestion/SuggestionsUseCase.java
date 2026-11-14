package dev.financas.classification.application.suggestion;

import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import dev.financas.classification.application.Labels;
import dev.financas.classification.application.Reclassifier;
import dev.financas.classification.application.correction.CorrectTransactionUseCase;
import dev.financas.classification.application.correction.CorrectTransactionUseCase.Command;
import dev.financas.classification.application.correction.CorrectTransactionUseCase.RuleDraft;
import dev.financas.classification.application.correction.CorrectTransactionUseCase.Scope;
import dev.financas.classification.application.payee.PayeeRepository;
import dev.financas.classification.domain.classifier.Classifier;
import dev.financas.classification.domain.payee.CounterpartyNames;
import dev.financas.classification.domain.payee.Payee;
import dev.financas.classification.domain.payee.PayeeIdentifier;
import dev.financas.classification.domain.payee.Payees;
import dev.financas.classification.domain.rule.Direction;
import dev.financas.classification.domain.suggestion.JoinSuggestions;
import dev.financas.classification.domain.suggestion.RuleHints;
import dev.financas.classification.domain.suggestion.RuleSuggestions;
import dev.financas.classification.domain.suggestion.RuleSuggestions.Proposal;
import dev.financas.ledger.application.transaction.TransactionRepository;
import dev.financas.ledger.domain.transaction.ReportedCounterparty;
import dev.financas.ledger.domain.transaction.Transaction;

/**
 * As sugestões (ADR-0012, item 7; ADR-0014, item 6): de regra, para uma transação, com a frase e
 * quantas mudam ao aceitar; e de junção, com "não é a mesma coisa". Aceitar é a correção (favorecido
 * ou regra) ou o juntar do Livro. Dispensar não passa pelo histórico.
 */
@Component
public class SuggestionsUseCase {

	private final TransactionRepository transactions;

	private final Reclassifier reclassifier;

	private final DismissalRepository dismissals;

	private final SuggestionCandidateRepository candidates;

	private final PayeeRepository payees;

	private final Clock clock;

	public SuggestionsUseCase(TransactionRepository transactions, Reclassifier reclassifier,
			DismissalRepository dismissals, SuggestionCandidateRepository candidates, PayeeRepository payees,
			Clock clock) {
		this.clock = clock;
		this.transactions = transactions;
		this.reclassifier = reclassifier;
		this.dismissals = dismissals;
		this.candidates = candidates;
		this.payees = payees;
	}

	/**
	 * Uma sugestão de regra para a tela.
	 *
	 * @param text    a frase
	 * @param command a correção que a aceita, já preenchida
	 */
	public record RuleSuggestion(String signature, RuleSuggestions.Kind kind, String text, Command command) {
	}

	/**
	 * As sugestões de regra da transação, lendo só o que a regra delas olha (#558, etapa 4): as escolhas à mão da mesma
	 * contraparte, de qualquer época, para a correção repetida, e as da mesma identidade na janela, para o "pede regra".
	 * O banco acha as contrapartes distintas de cada escopo; o cadastro diz quais são a mesma (o favorecido, ou o nome
	 * sem cadastro); as transações vêm pelos nomes informados delas, e o domínio filtra o resto.
	 */
	public List<RuleSuggestion> forTransaction(long transactionId) {
		Transaction tx = transactions.findExisting(transactionId);
		Optional<String> keyOf = RuleSuggestions.keyOf(tx);
		if (keyOf.isEmpty()) {
			return List.of();
		}
		String key = keyOf.get();
		LocalDate today = LocalDate.now(clock);
		SuggestionCandidateRepository.Scope manual = SuggestionCandidateRepository.Scope.manual();
		SuggestionCandidateRepository.Scope window = SuggestionCandidateRepository.Scope
			.between(RuleHints.windowStart(today), today);
		ReportedCounterparty reported = tx.facts().getFirst().counterparty();
		List<ReportedCounterparty> manualCounterparties = candidates.counterparties(manual);
		List<ReportedCounterparty> windowCounterparties = candidates.counterparties(window);
		Set<PayeeIdentifier> identifiers = new LinkedHashSet<>(PayeeIdentifier.of(reported));
		manualCounterparties.forEach(cp -> identifiers.addAll(PayeeIdentifier.of(cp)));
		windowCounterparties.forEach(cp -> identifiers.addAll(PayeeIdentifier.of(cp)));
		Payees owners = new Payees(payees.findOwners(identifiers));
		Optional<Long> payeeId = owners.resolve(reported).map(Payee::id);
		String identity = identityOf(owners, reported);
		// a mesma contraparte da correção repetida: o mesmo favorecido, ou, sem ele, o mesmo nome normalizado
		List<Long> sameIds = idsOf(manual, manualCounterparties.stream()
			.filter(cp -> payeeId.isPresent() ? payeeId.equals(owners.resolve(cp).map(Payee::id))
					: cp != null && key.equals(CounterpartyNames.key(cp.name())))
			.toList());
		List<ReportedCounterparty> sameIdentity = windowCounterparties.stream()
			.filter(cp -> identity.equals(identityOf(owners, cp)))
			.toList();
		// o "pede regra" pede ao menos RuleHints.MIN_MANUAL escolhas à mão da identidade na janela: sem elas (pelos
		// nomes, um superconjunto), a janela não é lida, e o domínio não acharia motivo
		List<Long> windowIds = idsOf(window.onlyManual(), sameIdentity).size() < RuleHints.MIN_MANUAL ? List.of()
				: idsOf(window, sameIdentity);
		Set<Long> wanted = new LinkedHashSet<>(sameIds);
		wanted.addAll(windowIds);
		List<Transaction> found = transactions.findByIds(wanted);
		Set<Long> same = Set.copyOf(sameIds);
		Set<Long> inWindow = Set.copyOf(windowIds);
		List<Transaction> involved = new ArrayList<>(found);
		involved.add(tx);
		Classifier classifier = reclassifier.classifierFor(involved);
		Set<String> dismissed = dismissals.findStartingWith(DismissalRepository.Kind.RULE,
				List.of("REPEATED:" + key + ":", "NEEDS_RULE:" + identity + ":"));
		return RuleSuggestions
			.forTransaction(tx, found.stream().filter(other -> same.contains(other.id())).toList(),
					found.stream().filter(other -> inWindow.contains(other.id())).toList(), classifier, dismissed, today)
			.stream()
			.map(s -> {
				Command command = commandFor(tx, s.proposal(), s.adopt());
				return new RuleSuggestion(s.signature(), s.kind(), text(s, classifier), command);
			})
			.toList();
	}

	@Transactional
	public void dismissRule(String signature) {
		dismissals.add(DismissalRepository.Kind.RULE, signature);
	}

	/**
	 * Uma junção sugerida com o nome mostrado de cada lado (a resolução, nunca o texto do banco, ADR-0046).
	 *
	 * @param firstName  o nome mostrado da que fica
	 * @param secondName o nome mostrado da que some
	 */
	public record Join(JoinSuggestions.JoinSuggestion suggestion, String firstName, String secondName) {
	}

	/**
	 * As junções sugeridas, das datas mais próximas. Lê só os grupos de mesmo valor que têm um par possível
	 * ({@link JoinSuggestions#candidates}, no banco; #558, etapa 4), e os descartes dos pares que a regra aceita.
	 */
	public List<Join> joins() {
		List<Transaction> all = transactions.findByIds(candidates.joinCandidates(JoinSuggestions.MAX_DAYS));
		Classifier classifier = reclassifier.classifierFor(all);
		Set<String> dismissed = dismissals.find(DismissalRepository.Kind.JOIN,
				JoinSuggestions.signatures(all, classifier));
		return JoinSuggestions.find(all, classifier, dismissed)
			.stream()
			.map(s -> new Join(s, classifier.resolve(s.first()).name(), classifier.resolve(s.second()).name()))
			.toList();
	}

	@Transactional
	public void dismissJoin(String signature) {
		dismissals.add(DismissalRepository.Kind.JOIN, signature);
	}

	/** Quem está do outro lado da contraparte, como {@link Classifier#identityOf}: o favorecido, senão o nome. */
	private static String identityOf(Payees owners, ReportedCounterparty reported) {
		Optional<Payee> payee = owners.resolve(reported);
		if (payee.isPresent()) {
			return "payee:" + payee.get().id();
		}
		String key = reported == null ? null : CounterpartyNames.key(reported.name());
		return key == null ? null : "key:" + key;
	}

	/** As transações do escopo com um fato destas contrapartes, pelos nomes informados (o domínio confere o resto). */
	private List<Long> idsOf(SuggestionCandidateRepository.Scope scope, List<ReportedCounterparty> counterparties) {
		if (counterparties.isEmpty()) {
			return List.of();
		}
		Set<String> names = new LinkedHashSet<>();
		boolean withoutName = false;
		for (ReportedCounterparty cp : counterparties) {
			if (cp == null || cp.name() == null) {
				withoutName = true;
			}
			else {
				names.add(cp.name());
			}
		}
		return candidates.withCounterpartyNames(scope, names, withoutName);
	}

	private static Command commandFor(Transaction tx, Proposal p, List<Long> adopt) {
		if (p.isPayeeDefault()) {
			return new Command(tx.id(), Scope.PAYEE, p.accountId(), p.title(), null, null, null, null, null);
		}
		// a sugestão vale para o sentido da transação (a correção de regra não o força mais)
		Direction direction = Classifier.theFact(tx).map(Direction::of).orElse(null);
		RuleDraft draft = new RuleDraft(null, true, null, null, null, null, null, direction, p.amountMin(),
				p.amountMax(), null, null, null, null);
		return new Command(tx.id(), Scope.RULE, p.accountId(), p.title(), null, null, draft, Set.copyOf(adopt), null);
	}

	/** O motivo de o favorecido pedir regra, por inteiro (ADR-0039, item 4). */
	public static String reason(RuleHints.Hint hint) {
		String days = " nos últimos " + RuleHints.WINDOW_DAYS + " dias";
		return switch (hint.signal()) {
			case MIXED_CATEGORIES -> hint.count() + " à mão em " + hint.categories() + " categorias diferentes" + days;
			case REPEATED_AMOUNT -> hint.count() + " de " + Labels.money(hint.amount().setScale(2))
					+ " à mão" + days + ", entre valores diferentes";
			case OVERRIDDEN -> hint.count() + " trocadas à mão da categoria da regra" + days;
		};
	}

	private static String text(RuleSuggestions.Suggestion s, Classifier classifier) {
		String account = Labels.account(classifier, s.proposal().accountId());
		return switch (s.kind()) {
			case NEEDS_RULE -> "Este favorecido: " + reason(s.hint()) + ". Definir uma regra?";
			case REPEATED -> s.proposal().isPayeeDefault()
					? "Você pôs " + s.sameCount() + " deste favorecido em " + account
							+ " à mão. Sempre que for ele, " + account + "?"
					: "Você pôs " + s.sameCount() + " de " + Labels.money(s.proposal().amountMin())
							+ " para este favorecido em " + account + " à mão. Criar a regra?";
		};
	}
}
