package dev.financas.classification.application.resolution;

import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import dev.financas.classification.domain.classifier.Resolution;

/**
 * Port da resolução gravada (ADR-0012, item 9; ADR-0017). Derivada: gravar não passa pelo
 * histórico. Sai junto com a transação.
 */
public interface ResolutionRepository {

	Optional<Resolution> find(long transactionId);

	/** As destas transações, pela transação (as sem resolução gravada ficam de fora). */
	Map<Long, Resolution> findByTransactions(Collection<Long> transactionIds);

	void save(long transactionId, Resolution resolution);

	/**
	 * As transações de um CNPJ (#558, etapa 5), um superconjunto que o domínio filtra: as que a resolução gravada dá a
	 * um destes favorecidos e as que têm um lançamento de fato cujo documento informado, sem a máscara de costume, é
	 * esse; por id.
	 */
	List<Long> transactionsOfDocument(String cnpj, Collection<Long> payeeIds);

	/**
	 * O uso de uma regra: quantas transações a seguem (dela vem o nome, a conta ou o extraordinário, na resolução
	 * gravada) e a data da mais recente.
	 */
	record RuleUse(int count, LocalDate last) {
	}

	/** O uso de cada regra seguida por alguma transação, pela regra; agregado no banco (#558, etapa 3). */
	Map<Long, RuleUse> ruleUses();

	/**
	 * O uso de um favorecido: quantas transações a resolução gravada dá a ele e o nome mostrado na mais recente
	 * (nulo se nenhuma o tem).
	 */
	record PayeeUse(int count, String lastName) {
	}

	/** O uso destes favorecidos, pelo favorecido (os sem transação ficam de fora); agregado no banco (#573). */
	Map<Long, PayeeUse> payeeUses(Collection<Long> payeeIds);

	/**
	 * O nome mostrado na transação mais recente de cada um destes favorecidos, pelo favorecido (os sem nome gravado
	 * ficam de fora); para a busca do seletor (#573).
	 */
	Map<Long, String> lastPayeeNames(Collection<Long> payeeIds);

	/** Os favorecidos com mais transações na resolução gravada, do mais usado ao menos; até {@code limit} (#573). */
	List<Long> mostUsedPayees(int limit);
}
