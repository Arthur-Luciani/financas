package dev.financas.application.rule;

import java.util.List;
import java.util.Optional;

import dev.financas.domain.rule.Rule;

/** Port de persistencia de {@link Rule}, implementado por {@code infra.rule}. */
public interface RuleRepository {

	/** Cria (sem id) ou atualiza no lugar (com id), com a prioridade que a regra traz. */
	Rule save(Rule rule);

	Optional<Rule> findById(long id);

	/** Todas, em ordem de prioridade (inclusive as desligadas). */
	List<Rule> findAll();

	void deleteById(long id);

	/** Grava a regra com o id que ela ja tem, recriando-a se nao existe mais (desfazer). */
	Rule restore(Rule rule);

	/** A prioridade para uma regra nova entrar no topo (antes de todas). */
	default int topPriority() {
		return findAll().stream().mapToInt(Rule::priority).min().orElse(1) - 1;
	}
}
