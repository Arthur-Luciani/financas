package dev.financas.classification.application.order;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

/**
 * O registro dos layouts dos emails (port, ADR-0042): cada email de um remetente com tradutor ganha uma assinatura;
 * o layout novo e o email que o tradutor reconheceu e não leu deixam um esqueleto mascarado na pasta de dados, e a
 * cobertura os lista. Guarda só a assinatura, o {@code Message-ID} e o quê aconteceu, nunca o corpo.
 */
public interface LayoutLog {

	/**
	 * Registra o email visto. Idempotente por {@code Message-ID}. Falha de gravação do esqueleto não derruba a rodada:
	 * a implementação registra o aviso e tenta de novo no próximo email do mesmo layout.
	 *
	 * @param translator o nome do tradutor que cuidou do email
	 * @param layout     a assinatura do layout
	 * @param read       se o tradutor leu o pedido
	 */
	void seen(MailMessage message, String translator, String layout, boolean read);

	/** Os layouts vistos pela primeira vez no período, por loja. */
	List<NewLayout> newLayouts(LocalDate from, LocalDate to);

	/** Os emails que um tradutor reconheceu e não leu no período, por loja. */
	Map<String, Integer> unreadByStore(LocalDate from, LocalDate to);

	record NewLayout(String store, String signature, Instant at) {
	}
}
