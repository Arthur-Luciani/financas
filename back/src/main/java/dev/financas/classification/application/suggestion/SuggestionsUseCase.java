package dev.financas.classification.application.suggestion;

import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;

import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import dev.financas.classification.application.Labels;
import dev.financas.classification.application.Reclassifier;
import dev.financas.classification.application.correction.CorrectTransactionUseCase;
import dev.financas.classification.application.correction.CorrectTransactionUseCase.Command;
import dev.financas.classification.application.correction.CorrectTransactionUseCase.RuleDraft;
import dev.financas.classification.application.correction.CorrectTransactionUseCase.Scope;
import dev.financas.classification.domain.classifier.Classifier;
import dev.financas.classification.domain.payee.DisplayNames;
import dev.financas.classification.domain.payee.Payee;
import dev.financas.classification.domain.rule.Direction;
import dev.financas.classification.domain.suggestion.JoinSuggestions;
import dev.financas.classification.domain.suggestion.RuleHints;
import dev.financas.classification.domain.suggestion.RuleSuggestions;
import dev.financas.classification.domain.suggestion.RuleSuggestions.Proposal;
import dev.financas.ledger.application.transaction.TransactionRepository;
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

	private final CorrectTransactionUseCase correct;

	private final DismissalRepository dismissals;

	private final Clock clock;

	public SuggestionsUseCase(TransactionRepository transactions, Reclassifier reclassifier,
			CorrectTransactionUseCase correct, DismissalRepository dismissals, Clock clock) {
		this.clock = clock;
		this.transactions = transactions;
		this.reclassifier = reclassifier;
		this.correct = correct;
		this.dismissals = dismissals;
	}

	/**
	 * Uma sugestão de regra para a tela.
	 *
	 * @param text    a frase
	 * @param command a correção que a aceita, já preenchida
	 * @param reach   quantas transações mudam ao aceitar
	 */
	public record RuleSuggestion(String signature, RuleSuggestions.Kind kind, String text, Command command,
			int reach) {
	}

	public List<RuleSuggestion> forTransaction(long transactionId) {
		Transaction tx = transactions.findExisting(transactionId);
		Classifier classifier = reclassifier.classifier();
		return RuleSuggestions
			.forTransaction(tx, transactions.findAll(), classifier, dismissals.findAll(DismissalRepository.Kind.RULE),
					LocalDate.now(clock))
			.stream()
			.map(s -> {
				Command command = commandFor(tx, s.proposal(), s.adopt());
				return new RuleSuggestion(s.signature(), s.kind(), text(tx, s, classifier), command,
						// a prévia da correção pede uma conta; sem ela (o "pede regra"), o diálogo mostra a prévia
						command.accountId() == null ? 0 : correct.preview(command).changes().size());
			})
			.toList();
	}

	@Transactional
	public void dismissRule(String signature) {
		dismissals.add(DismissalRepository.Kind.RULE, signature);
	}

	/** As junções sugeridas, das datas mais próximas. */
	public List<JoinSuggestions.JoinSuggestion> joins() {
		return JoinSuggestions.find(transactions.findAll(), reclassifier.classifier(),
				dismissals.findAll(DismissalRepository.Kind.JOIN));
	}

	@Transactional
	public void dismissJoin(String signature) {
		dismissals.add(DismissalRepository.Kind.JOIN, signature);
	}

	private static Command commandFor(Transaction tx, Proposal p, List<Long> adopt) {
		if (p.isPayeeDefault()) {
			return new Command(tx.id(), Scope.PAYEE, p.accountId(), p.title(), null, null, null, null, null);
		}
		// a sugestão vale para o sentido da transação (a correção de regra não o força mais)
		Direction direction = Classifier.theFact(tx).map(Direction::of).orElse(null);
		RuleDraft draft = new RuleDraft(null, p.byPayee(), p.counterpartyOp(), p.counterpartyText(), null, null, null,
				direction, p.amountMin(), p.amountMax(), null, null, null, null);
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

	/**
	 * O nome que a tela mostra para a contraparte: o apelido do favorecido ou, sem ele, o nome do banco em
	 * caixa normal (ADR-0030), o mesmo do cabeçalho.
	 */
	private static String shownName(Transaction tx, RuleSuggestions.Suggestion s, Classifier classifier) {
		return classifier.payeeOf(tx).map(Payee::nickname).orElseGet(() -> DisplayNames.of(s.name()));
	}

	/** O favorecido parecido como a tela o mostra: o apelido como foi digitado; sem ele, o nome do banco em caixa normal. */
	private static String similarName(Classifier classifier, Long payeeId) {
		return classifier.payees()
			.byId(payeeId)
			.map(p -> p.nickname() != null ? p.nickname() : DisplayNames.of(p.label()))
			.orElseGet(() -> Labels.payee(classifier, payeeId));
	}

	private static String text(Transaction tx, RuleSuggestions.Suggestion s, Classifier classifier) {
		String account = Labels.account(classifier, s.proposal().accountId());
		String name = shownName(tx, s, classifier);
		return switch (s.kind()) {
			case NEEDS_RULE -> name + ": " + reason(s.hint()) + ". Definir uma regra?";
			case REPEATED -> s.proposal().isPayeeDefault()
					? "Você pôs " + s.sameCount() + " de " + name + " em " + account + " à mão. Sempre que for "
							+ name + ", " + account + "?"
					: "Você pôs " + s.sameCount() + " de " + Labels.money(s.proposal().amountMin()) + " para "
							+ name + " em " + account + " à mão. Criar a regra?";
			case SIMILAR -> name + " parece " + similarName(classifier, s.payeeId())
					+ ". Tudo cujo nome começa com " + s.proposal().counterpartyText() + " em " + account + "?";
		};
	}
}
