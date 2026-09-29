package dev.financas.application.transaction;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.NoSuchElementException;

import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import dev.financas.application.category.CategoryRepository;
import dev.financas.application.rule.RuleRepository;
import dev.financas.domain.rule.CategorizationRule;
import dev.financas.domain.transaction.CategorySource;
import dev.financas.domain.transaction.Transaction;

/**
 * Caso de uso: corrigir a categoria (e/ou o "extraordinario") de uma transacao ja
 * categorizada, a partir da tela do mes.
 *
 * <ul>
 * <li>{@code updateRule = false}: so esta transacao muda (fica {@code MANUAL}, e nenhuma
 * regra futura a sobrescreve).</li>
 * <li>{@code updateRule = true}: a regra do favorecido passa a apontar para a nova
 * categoria (ou e criada), e todas as transacoes que seguiam a regra - de qualquer mes -
 * e as pendentes do mesmo favorecido mudam junto. As que o usuario ajustou a mao
 * ({@code MANUAL}) sao preservadas.</li>
 * </ul>
 *
 * @return quantas transacoes mudaram
 */
@Component
public class RecategorizeUseCase {

	private final TransactionRepository transactionRepository;
	private final CategoryRepository categoryRepository;
	private final RuleRepository ruleRepository;

	public RecategorizeUseCase(TransactionRepository transactionRepository, CategoryRepository categoryRepository,
			RuleRepository ruleRepository) {
		this.transactionRepository = transactionRepository;
		this.categoryRepository = categoryRepository;
		this.ruleRepository = ruleRepository;
	}

	public record Command(long transactionId, long categoryId, boolean extraordinary, boolean updateRule) {
	}

	@Transactional
	public int execute(Command command) {
		Transaction transaction = transactionRepository.findById(command.transactionId())
			.orElseThrow(() -> new NoSuchElementException("Transação " + command.transactionId() + " não existe"));
		categoryRepository.findActive(command.categoryId());

		String key = transaction.counterpartyKey();
		boolean followsRule = command.updateRule() && key != null;
		transactionRepository.save(transaction
			.categorize(command.categoryId(), followsRule ? CategorySource.RULE : CategorySource.MANUAL)
			.withExtraordinary(command.extraordinary()));
		if (!followsRule) {
			return 1;
		}

		Instant now = Instant.now();
		ruleRepository.save(ruleRepository.findByCounterpartyKey(key)
			.map(rule -> rule.withCategory(command.categoryId(), now))
			.orElseGet(() -> CategorizationRule.createNew(key, command.categoryId(), now)));

		int changed = 1;
		for (Transaction other : ruleFollowers(transaction)) {
			if (other.categoryId() == null || other.categoryId() != command.categoryId()) {
				transactionRepository.save(other.categorize(command.categoryId(), CategorySource.RULE));
				changed++;
			}
		}
		return changed;
	}

	/**
	 * Quantas transacoes o escopo "sempre para este favorecido" alcanca: esta mais as que
	 * seguem a regra e as pendentes do mesmo favorecido. E o numero que a tela mostra antes
	 * de salvar; 0 se a transacao nao tem favorecido (nao ha regra possivel).
	 */
	public int ruleScope(long transactionId) {
		Transaction transaction = transactionRepository.findById(transactionId)
			.orElseThrow(() -> new NoSuchElementException("Transação " + transactionId + " não existe"));
		return transaction.counterpartyKey() == null ? 0 : 1 + ruleFollowers(transaction).size();
	}

	/** Outras transacoes do mesmo favorecido que seguem a regra (RULE) ou estao pendentes. */
	private List<Transaction> ruleFollowers(Transaction transaction) {
		String key = transaction.counterpartyKey();
		List<Transaction> candidates = new ArrayList<>(transactionRepository.findByCategorySource(CategorySource.RULE));
		candidates.addAll(transactionRepository.findPending());
		return candidates.stream()
			.filter(t -> !t.id().equals(transaction.id()) && key.equals(t.counterpartyKey()))
			.toList();
	}
}
