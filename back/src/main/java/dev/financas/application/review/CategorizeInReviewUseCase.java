package dev.financas.application.review;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.Set;
import java.util.stream.Collectors;

import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import dev.financas.application.category.CategoryRepository;
import dev.financas.application.history.ChangeCause;
import dev.financas.application.history.ChangeRecorder;
import dev.financas.application.history.Labels;
import dev.financas.application.payee.PayeeRepository;
import dev.financas.application.rule.Reclassifier;
import dev.financas.application.rule.RuleRepository;
import dev.financas.application.transaction.TransactionRepository;
import dev.financas.domain.payee.Payee;
import dev.financas.domain.rule.Rule;
import dev.financas.domain.transaction.CategorySource;
import dev.financas.domain.transaction.Transaction;

/**
 * Caso de uso: o usuario escolheu a categoria de uma transacao pendente na revisao.
 *
 * <ul>
 * <li>{@link Scope#ONLY_THIS}: so esta transacao muda. {@code title} nao nulo da nome a
 * ela (vazio tira).</li>
 * <li>{@link Scope#PAYEE} ("lembrar para Fulano"): a categoria vira a categoria padrao do
 * favorecido (cadastrado agora, se preciso), e o nome digitado vira o apelido dele.</li>
 * <li>{@link Scope#AMOUNT} ("lembrar quando for R$ X"): uma regra de valor exato para o
 * favorecido, no topo da prioridade, da a categoria, o nome digitado e o extraordinario.</li>
 * </ul>
 *
 * Lembrando, o cadastro e reaplicado: as pendentes que ele passa a alcancar "saem da fila
 * juntas" e as que ja o seguiam mudam junto.
 */
@Component
public class CategorizeInReviewUseCase {

	private final TransactionRepository transactionRepository;
	private final CategoryRepository categoryRepository;
	private final PayeeRepository payeeRepository;
	private final RuleRepository ruleRepository;
	private final Reclassifier reclassifier;
	private final ChangeRecorder recorder;

	public CategorizeInReviewUseCase(TransactionRepository transactionRepository,
			CategoryRepository categoryRepository, PayeeRepository payeeRepository, RuleRepository ruleRepository,
			Reclassifier reclassifier, ChangeRecorder recorder) {
		this.transactionRepository = transactionRepository;
		this.categoryRepository = categoryRepository;
		this.payeeRepository = payeeRepository;
		this.ruleRepository = ruleRepository;
		this.reclassifier = reclassifier;
		this.recorder = recorder;
	}

	public enum Scope {
		ONLY_THIS, PAYEE, AMOUNT
	}

	/** @param title nome digitado; nulo = nao mexe no nome */
	public record Command(long transactionId, long categoryId, boolean extraordinary, Scope scope, String title) {
	}

	@Transactional
	public ReviewResult execute(Command command) {
		return recorder.within(ChangeCause.REVIEW, () -> executeRecorded(command));
	}

	private ReviewResult executeRecorded(Command command) {
		Transaction transaction = transactionRepository.findById(command.transactionId())
			.orElseThrow(() -> new NoSuchElementException("Transação " + command.transactionId() + " não existe"));
		if (!transaction.isPending()) {
			throw new IllegalStateException("Transação " + command.transactionId() + " já foi categorizada");
		}
		categoryRepository.findActive(command.categoryId());

		String key = transaction.counterpartyKey();
		Scope scope = key == null || command.scope() == null ? Scope.ONLY_THIS : command.scope();
		boolean remember = scope != Scope.ONLY_THIS;
		String typed = command.title() == null ? null : command.title().strip();
		String typedForPayee = typed == null || typed.equals(transaction.originalName()) ? null : typed;

		Payee payee = null;
		if (remember) {
			Instant now = Instant.now();
			payee = payeeRepository.findByKey(key).orElseGet(() -> Payee.createFor(key, now));
			if (scope == Scope.PAYEE) {
				payee = payee.withDefaultCategory(command.categoryId(), now);
				if (typed != null) {
					payee = payee.withNickname(typedForPayee, now);
				}
			}
			payee = payeeRepository.save(payee);
			if (scope == Scope.AMOUNT) {
				ruleRepository.save(Rule.exactly(payee.id(), transaction, typedForPayee, command.categoryId(),
						command.extraordinary())
					.withPriority(ruleRepository.topPriority()));
			}
		}

		// lembrando, o nome digitado foi para o cadastro: a transacao fica sem nome proprio
		Transaction decided = transaction.categorize(command.categoryId(), CategorySource.MANUAL)
			.withExtraordinary(command.extraordinary());
		if (remember && typed != null) {
			decided = decided.withTitle(null);
		}
		else if (typed != null) {
			String withoutTitle = reclassifier.classifier().nameOf(transaction.withTitle(null)).name();
			decided = decided.withTitle(typed.equals(withoutTitle) ? null : typed);
		}

		List<Long> changed = new ArrayList<>();
		changed.add(transaction.id());
		if (remember) {
			// so as pendentes "saem da fila"; o desfazer (historico) volta todas
			Set<Long> pendingBefore = reclassifier.followers()
				.stream()
				.filter(Transaction::isPending)
				.map(Transaction::id)
				.collect(Collectors.toSet());
			transactionRepository.save(decided);
			for (Transaction other : reclassifier.reapply()) {
				if (!other.id().equals(transaction.id()) && pendingBefore.contains(other.id()) && !other.isPending()) {
					changed.add(other.id());
				}
			}
		}
		else {
			transactionRepository.save(decided);
		}
		String name = reclassifier.classifier().nameOf(decided).name();
		String remembered = switch (scope) {
			case ONLY_THIS -> "";
			case PAYEE -> " · lembrar para " + Labels.payee(payee);
			case AMOUNT -> " · lembrar quando for R$ " + transaction.amount().abs().toPlainString();
		};
		recorder.describe("Revisão: " + name + " → " + Labels.category(categoryRepository, command.categoryId())
				+ remembered);
		return new ReviewResult(changed, remember);
	}
}
