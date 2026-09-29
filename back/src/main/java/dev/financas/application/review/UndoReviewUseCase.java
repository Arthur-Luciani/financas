package dev.financas.application.review;

import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import dev.financas.application.rule.RuleRepository;
import dev.financas.application.transaction.TransactionRepository;
import dev.financas.domain.transaction.Transaction;

/**
 * Caso de uso: desfazer a ultima decisao da revisao, a partir do {@link ReviewResult}
 * devolvido por {@link CategorizeInReviewUseCase}: as transacoes voltam a ficar pendentes
 * (a escolhida com o nome que tinha antes) e a regra criada (se houve) e apagada.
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
			transactionRepository.findById(id).ifPresent(t -> {
				Transaction reverted = t.uncategorize();
				boolean chosen = id.equals(decision.transactionIds().getFirst());
				transactionRepository.save(chosen && decision.titleChanged()
						? reverted.withTitle(decision.previousTitle()) : reverted);
			});
		}
		if (decision.createdRuleId() != null) {
			ruleRepository.deleteById(decision.createdRuleId());
		}
	}
}
