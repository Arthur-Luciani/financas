package dev.financas.application.review;

import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import dev.financas.application.rule.RuleRepository;
import dev.financas.application.transaction.TransactionRepository;

/**
 * Caso de uso: desfazer a ultima decisao da revisao, a partir do {@link ReviewResult}
 * devolvido por {@link CategorizeInReviewUseCase}: as transacoes voltam a ficar pendentes
 * e a regra criada (se houve) e apagada.
 */
@Component
public class UndoReviewUseCase {

	private final TransactionRepository transactionRepository;
	private final RuleRepository ruleRepository;

	public UndoReviewUseCase(TransactionRepository transactionRepository, RuleRepository ruleRepository) {
		this.transactionRepository = transactionRepository;
		this.ruleRepository = ruleRepository;
	}

	@Transactional
	public void execute(ReviewResult decision) {
		for (Long id : decision.transactionIds()) {
			transactionRepository.findById(id).ifPresent(t -> transactionRepository.save(t.uncategorize()));
		}
		if (decision.createdRuleId() != null) {
			ruleRepository.deleteById(decision.createdRuleId());
		}
	}
}
