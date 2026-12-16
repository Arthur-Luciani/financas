package dev.financas.classification.application.tally;

import java.util.Collection;
import java.util.List;
import java.util.Map;

import dev.financas.classification.domain.guess.CategoryGuesses;

/**
 * O histórico agregado no banco (#558, etapa 3; ADR-0052, item 6, "agregado"): uma linha por grupo, não por transação.
 * A conta fica no SQL; o que só o domínio sabe (o favorecido de cada contraparte) o classificador tira da contraparte
 * de cada grupo, que é a mesma em todas as transações dele.
 */
public interface TallyRepository {

	/**
	 * Os grupos do palpite da revisão: as classificadas com um fato só e uma contrapartida, por contraparte informada,
	 * direção e conta; na ordem da primeira transação de cada grupo (como {@link CategoryGuesses#tallies}).
	 */
	List<CategoryGuesses.Tally> classified();

	/** Os grupos pela contraparte do primeiro fato ({@link CounterpartyTally}), na ordem da primeira transação de cada um. */
	List<CounterpartyTally> byCounterparty();

	/**
	 * Os grupos de {@link #byCounterparty} só destas identidades (#574, etapa 2), pela resolução gravada: a de cada
	 * transação é o favorecido dela ({@code payee:3}) ou, sem favorecido, a chave do nome informado ({@code key:ZAMP S
	 * A}). Por identidade, na ordem da primeira transação de cada grupo; a identidade sem transação fica de fora.
	 */
	Map<String, List<CounterpartyTally>> byIdentity(Collection<Long> payeeIds, Collection<String> keys);
}
