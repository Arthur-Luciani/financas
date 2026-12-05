package dev.financas.classification.application.rule;

import java.util.Collection;
import java.util.List;

import dev.financas.classification.domain.classifier.Candidates;
import dev.financas.classification.domain.rule.Rule;

/**
 * As regras candidatas (port; ADR-0052, item 6; #558): o banco devolve só as que podem casar, o {@code Classifier}
 * decide. Devolve o mesmo que {@link Candidates#mayMatch} sobre a tabela inteira.
 */
public interface CandidateRuleRepository {

	/**
	 * Todas as regras dos favorecidos dados (ligadas ou não) e as ligadas sem favorecido que algum sujeito admite
	 * ({@link Candidates.Subject#admits}), em ordem de prioridade.
	 */
	List<Rule> findCandidates(Collection<Candidates.Subject> subjects, Collection<Long> payeeIds);
}
