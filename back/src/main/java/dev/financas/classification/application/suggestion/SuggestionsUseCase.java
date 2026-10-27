package dev.financas.classification.application.suggestion;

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
import dev.financas.classification.domain.suggestion.JoinSuggestions;
import dev.financas.classification.domain.suggestion.RuleSuggestions;
import dev.financas.classification.domain.rule.Direction;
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

	public SuggestionsUseCase(TransactionRepository transactions, Reclassifier reclassifier,
			CorrectTransactionUseCase correct, DismissalRepository dismissals) {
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
			.forTransaction(tx, transactions.findAll(), classifier, dismissals.findAll(DismissalRepository.Kind.RULE))
			.stream()
			.map(s -> {
				Command command = commandFor(tx, s.proposal(), s.adopt());
				return new RuleSuggestion(s.signature(), s.kind(), text(s, classifier), command,
						correct.preview(command).changes().size());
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

	private static String text(RuleSuggestions.Suggestion s, Classifier classifier) {
		String account = Labels.account(classifier, s.proposal().accountId());
		return switch (s.kind()) {
			case REPEATED -> s.proposal().isPayeeDefault()
					? "Você pôs " + s.sameCount() + " de " + s.name() + " em " + account + " à mão. Sempre que for "
							+ s.name() + ", " + account + "?"
					: "Você pôs " + s.sameCount() + " de " + Labels.money(s.proposal().amountMin()) + " para "
							+ s.name() + " em " + account + " à mão. Criar a regra?";
			case SIMILAR -> s.name() + " parece " + Labels.payee(classifier, s.payeeId())
					+ ". Tudo cujo nome começa com " + s.proposal().counterpartyText() + " em " + account + "?";
		};
	}
}
