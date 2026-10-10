package dev.financas.sources.domain.snapshot;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Objects;

import dev.financas.ledger.domain.Money;
import dev.financas.ledger.domain.transaction.Channel;
import dev.financas.ledger.domain.transaction.Entry;
import dev.financas.ledger.domain.transaction.EntryStatus;
import dev.financas.ledger.domain.transaction.ReportedCounterparty;

/**
 * Uma transação como a fonte a informou, já traduzida para o vocabulário do Livro (ADR-0014, item
 * 8): o fato que vira, ou revisa, um lançamento de fato. O dado bruto fica no registro de origem.
 *
 * @param externalId        o id da transação na fonte
 * @param providerId        o id da transação na instituição, quando a fonte informa: o elo entre
 *                          ids diferentes da mesma transação (o pendente que volta efetivado com
 *                          outro id)
 * @param accountExternalId o id da conta na fonte
 * @param amount            no sinal do livro, duas casas, nunca zero
 * @param date              a data na conta
 * @param status            pendente ou efetivado; a fonte não informa "removido" (é ausência)
 * @param suggestedNote     a mensagem que veio com o pagamento (a do Pix), sugerida como anotação
 */
public record SourceTransaction(String externalId, String providerId, String accountExternalId, BigDecimal amount,
		LocalDate date, EntryStatus status, Channel channel, String description, ReportedCounterparty counterparty,
		String suggestedNote) {

	public SourceTransaction {
		externalId = requireText(externalId, "externalId");
		accountExternalId = requireText(accountExternalId, "accountExternalId");
		providerId = clean(providerId);
		amount = Money.of(amount);
		if (amount.signum() == 0) {
			throw new IllegalArgumentException("Transação da fonte de valor zero");
		}
		Objects.requireNonNull(date, "date must not be null");
		Objects.requireNonNull(status, "status must not be null");
		if (status == EntryStatus.REMOVED) {
			throw new IllegalArgumentException("A fonte não informa transação removida: ela some");
		}
		description = clean(description);
		suggestedNote = clean(suggestedNote);
	}

	/** O lançamento de fato já diz o mesmo que esta transação? */
	public boolean sameFactAs(Entry entry) {
		return amount.compareTo(entry.amount()) == 0 && date.equals(entry.postedOn()) && status == entry.status()
				&& channel == entry.channel() && Objects.equals(description, entry.description())
				&& Objects.equals(counterparty, entry.counterparty());
	}

	private static String requireText(String text, String name) {
		if (text == null || text.isBlank()) {
			throw new IllegalArgumentException(name + " must not be blank");
		}
		return text.strip();
	}

	private static String clean(String text) {
		return text == null || text.isBlank() ? null : text.strip();
	}
}
