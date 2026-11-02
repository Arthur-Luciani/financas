package dev.financas.classification.application.order;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

/** As configurações da busca de pedidos (port), lidas a cada rodada. Vazio quando o email não está configurado. */
public interface OrderSettings {

	Optional<Search> current();

	/**
	 * O que a rodada precisa saber da configuração.
	 *
	 * @param since  só os gastos desta data em diante são buscados
	 * @param ignore remetentes (ou pedaços do endereço) cujos emails nunca valem
	 */
	record Search(LocalDate since, List<String> ignore) {
	}
}
