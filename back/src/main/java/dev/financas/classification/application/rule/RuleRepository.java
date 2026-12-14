package dev.financas.classification.application.rule;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Map;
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

	/** Onde a vizinha de uma regra é procurada ao subir e descer (#558, etapa 7). */
	enum Scope {
		/** todas as regras */
		ALL,
		/** as do mesmo favorecido da regra */
		PAYEE,
		/** as sem favorecido */
		GENERAL
	}

	/**
	 * Uma página das regras na ordem em que valem (mais condições primeiro, depois a prioridade, depois o id), só as
	 * ligadas ({@code true}), só as desligadas ({@code false}) ou todas ({@code null}) (#558, etapa 7).
	 */
	List<Rule> findEffective(Boolean enabled, int limit, int offset);

	/**
	 * As contagens da lista das regras, numa consulta só.
	 *
	 * @param all    todas
	 * @param off    as desligadas
	 * @param recent as criadas a partir do instante pedido; a sem data de criação não conta
	 */
	record Totals(int all, int off, int recent) {
	}

	/** Quantas regras há, quantas estão desligadas e quantas foram criadas a partir de {@code since}. */
	Totals totals(Instant since);

	/** A posição de cada regra na ordem em que valem, de 1 em diante, pelos ids dados. */
	Map<Long, Integer> positionsOf(Collection<Long> ids);

	/** A regra vizinha, acima ({@code delta} negativo) ou abaixo, na ordem em que valem, dentro do escopo. */
	Optional<Rule> neighbor(Rule rule, int delta, Scope scope);

	/** As regras destes favorecidos, em ordem de prioridade. */
	List<Rule> findByPayees(Collection<Long> payeeIds);

	/** As primeiras regras sem favorecido, na ordem em que valem. */
	List<Rule> findGeneral(int limit);

	/** Quantas regras não têm favorecido. */
	int countGeneral();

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
