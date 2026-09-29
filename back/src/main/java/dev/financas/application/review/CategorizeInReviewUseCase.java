package dev.financas.application.review;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.Objects;

import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import dev.financas.application.category.CategoryRepository;
import dev.financas.application.rule.RuleRepository;
import dev.financas.application.transaction.TransactionRepository;
import dev.financas.domain.rule.CategorizationRule;
import dev.financas.domain.transaction.CategorySource;
import dev.financas.domain.transaction.Transaction;

/**
 * Caso de uso: o usuario escolheu a categoria de uma transacao pendente na revisao.
 *
 * Com {@code remember}, cria a regra para o favorecido e categoriza na hora as outras
 * pendentes do mesmo favorecido (elas "saem da fila juntas"). Sem {@code remember}, so
 * esta transacao muda.
 *
 * {@code title} nao nulo da nome a transacao escolhida (vazio tira o nome). O nome nao
 * passa para as outras do favorecido: cada Pix para uma pessoa pode ser uma coisa.
 */
@Component
public class CategorizeInReviewUseCase {

	private final TransactionRepository transactionRepository;
	private final CategoryRepository categoryRepository;
	private final RuleRepository ruleRepository;

	public CategorizeInReviewUseCase(TransactionRepository transactionRepository,
			CategoryRepository categoryRepository, RuleRepository ruleRepository) {
		this.transactionRepository = transactionRepository;
		this.categoryRepository = categoryRepository;
		this.ruleRepository = ruleRepository;
	}

	/** @param title nome para a transacao escolhida; nulo = nao mexe no nome */
	public record Command(long transactionId, long categoryId, boolean extraordinary, boolean remember,
			String title) {
	}

	@Transactional
	public ReviewResult execute(Command command) {
		Transaction transaction = transactionRepository.findById(command.transactionId())
			.orElseThrow(() -> new NoSuchElementException("Transação " + command.transactionId() + " não existe"));
		if (!transaction.isPending()) {
			throw new IllegalStateException("Transação " + command.transactionId() + " já foi categorizada");
		}
		categoryRepository.findActive(command.categoryId());

		List<Long> changed = new ArrayList<>();
		Transaction decided = transaction.categorize(command.categoryId(), CategorySource.MANUAL)
			.withExtraordinary(command.extraordinary());
		if (command.title() != null) {
			decided = decided.withTitle(command.title());
		}
		boolean titleChanged = !Objects.equals(decided.title(), transaction.title());
		String previousTitle = titleChanged ? transaction.title() : null;
		transactionRepository.save(decided);
		changed.add(transaction.id());

		String key = transaction.counterpartyKey();
		if (!command.remember() || key == null) {
			return new ReviewResult(changed, null, titleChanged, previousTitle);
		}

		Instant now = Instant.now();
		Long createdRuleId = null;
		var existing = ruleRepository.findByCounterpartyKey(key);
		if (existing.isPresent()) {
			ruleRepository.save(existing.get().withCategory(command.categoryId(), now));
		}
		else {
			createdRuleId = ruleRepository.save(CategorizationRule.createNew(key, command.categoryId(), now)).id();
		}

		for (Transaction other : transactionRepository.findPending()) {
			if (key.equals(other.counterpartyKey())) {
				transactionRepository.save(other.categorize(command.categoryId(), CategorySource.RULE));
				changed.add(other.id());
			}
		}
		return new ReviewResult(changed, createdRuleId, titleChanged, previousTitle);
	}
}
