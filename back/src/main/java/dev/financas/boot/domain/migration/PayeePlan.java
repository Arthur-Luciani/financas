package dev.financas.boot.domain.migration;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * O que fazer com um favorecido antigo diante dos favorecidos que o Cofre já tem (cada nome é de no
 * máximo um). Se os nomes dele que o Cofre conhece são todos de um mesmo favorecido, é ele: o antigo é
 * reaproveitado (os nomes que faltam entram nele). Se são de favorecidos diferentes, cada nome fica
 * com quem já o tem, e o antigo nasce com os nomes livres.
 */
public sealed interface PayeePlan permits PayeePlan.Create, PayeePlan.Reuse, PayeePlan.Skip {

	/** Cria o favorecido com {@code names}; {@code taken} ficaram com favorecidos do Cofre. */
	record Create(List<String> names, List<String> taken) implements PayeePlan {
	}

	/** O favorecido do Cofre {@code payeeId} é o antigo: ganha {@code newNames}. */
	record Reuse(long payeeId, List<String> newNames) implements PayeePlan {
	}

	/** Nenhum nome livre e os tomados são de favorecidos diferentes: nada a migrar. */
	record Skip(List<String> taken) implements PayeePlan {
	}

	/**
	 * Planeja o que fazer com um favorecido do app antigo.
	 *
	 * @param owners o favorecido do Cofre de cada nome que já tem dono, pelo nome normalizado
	 */
	static PayeePlan of(V0Payee old, Map<String, Long> owners) {
		List<String> free = old.names().stream().filter(name -> !owners.containsKey(name)).toList();
		List<String> taken = old.names().stream().filter(owners::containsKey).toList();
		Set<Long> distinctOwners = taken.stream().map(owners::get).collect(Collectors.toSet());
		if (distinctOwners.size() == 1) {
			return new Reuse(distinctOwners.iterator().next(), free);
		}
		return free.isEmpty() ? new Skip(taken) : new Create(free, taken);
	}
}
