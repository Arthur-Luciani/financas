package dev.financas.classification.application.rule;

import java.util.Collection;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.Optional;
import java.util.OptionalInt;

import dev.financas.classification.domain.rule.Rule;

/** Port das regras. */
public interface RuleRepository {

	/** Todas, em ordem de prioridade. */
	List<Rule> findAll();

	Optional<Rule> findById(long id);

	/** As regras com estes ids (as que não existem não vêm), em ordem de prioridade. */
	List<Rule> findByIds(Collection<Long> ids);

	/** As regras que têm o favorecido como condição, em ordem de prioridade (#558, etapa 6). */
	List<Rule> findByPayee(long payeeId);

	/** Alguma regra tem o favorecido como condição? */
	boolean existsWithPayee(long payeeId);

	/** As regras de prioridade entre {@code from} e {@code to}, inclusive, em ordem de prioridade. */
	List<Rule> findByPriorityBetween(int from, int to);

	/** A maior prioridade (a regra que vale por último); vazio sem regra. */
	OptionalInt maxPriority();

	/** A menor prioridade (a regra do topo da ordem manual); vazio sem regra. */
	OptionalInt minPriority();

	/** Quantas regras há. */
	int count();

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
