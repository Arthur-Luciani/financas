package dev.financas.classification.application.rule;

import java.util.List;
import java.util.NoSuchElementException;
import java.util.Optional;

import dev.financas.classification.domain.rule.Rule;

/** Port das regras. */
public interface RuleRepository {

	/** Todas, em ordem de prioridade. */
	List<Rule> findAll();

	Optional<Rule> findById(long id);

	/**
	 * A regra com esse id.
	 *
	 * @throws NoSuchElementException se não existe
	 */
	default Rule findExisting(long id) {
		return findById(id).orElseThrow(() -> new NoSuchElementException("A regra " + id + " não existe"));
	}

	/**
	 * Grava: sem id, cria; com id, atualiza (ou recria com esse id, ao desfazer).
	 *
	 * @return a regra como ficou gravada
	 */
	Rule save(Rule rule);

	void delete(long id);
}
