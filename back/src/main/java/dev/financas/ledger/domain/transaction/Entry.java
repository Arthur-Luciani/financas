package dev.financas.ledger.domain.transaction;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.Objects;

import dev.financas.ledger.domain.Money;
import dev.financas.ledger.domain.account.Account;
import dev.financas.ledger.domain.account.AccountRef;

/**
 * Um lançamento: um valor com sinal numa conta (ADR-0014, item 1). O de fato está numa conta
 * acompanhada e veio de uma fonte, com meio, descrição e contraparte; a contrapartida é a decisão
 * de para onde o dinheiro foi, e não tem esses dados.
 *
 * @param id       nulo enquanto não persistido
 * @param amount   no sinal do livro, duas casas, nunca zero
 * @param postedOn a data na conta (no extrato, na fatura)
 */
public record Entry(Long id, AccountRef account, BigDecimal amount, LocalDate postedOn, EntryStatus status,
		EntryRole role, Channel channel, String description, ReportedCounterparty counterparty) {

	private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd/MM/yyyy");

	public Entry {
		Objects.requireNonNull(account, "account must not be null");
		Objects.requireNonNull(postedOn, "postedOn must not be null");
		Objects.requireNonNull(status, "status must not be null");
		Objects.requireNonNull(role, "role must not be null");
		amount = Money.of(amount);
		if (amount.signum() == 0) {
			throw new IllegalArgumentException("Lançamento de valor zero");
		}
		description = description == null || description.isBlank() ? null : description.strip();
		if (role == EntryRole.FACT && !account.isTracked()) {
			throw new IllegalArgumentException("Lançamento de fato só numa conta acompanhada");
		}
		if (role == EntryRole.COUNTER && (channel != null || description != null || counterparty != null)) {
			throw new IllegalArgumentException("A contrapartida não tem meio, descrição nem contraparte");
		}
	}

	/** Novo lançamento de fato na conta, que precisa aceitar lançamento nessa data. */
	public static Entry fact(Account account, BigDecimal amount, LocalDate postedOn, EntryStatus status,
			Channel channel, String description, ReportedCounterparty counterparty) {
		requireAccepts(account, postedOn);
		return new Entry(null, account.ref(), amount, postedOn, status, EntryRole.FACT, channel, description,
				counterparty);
	}

	/** Nova contrapartida (a transação é quem decide o valor e o status). */
	public static Entry counter(AccountRef account, BigDecimal amount, LocalDate postedOn, EntryStatus status) {
		return new Entry(null, account, amount, postedOn, status, EntryRole.COUNTER, null, null, null);
	}

	static void requireAccepts(Account account, LocalDate date) {
		if (!account.acceptsEntryOn(date)) {
			throw new IllegalArgumentException(
					"A conta \"" + account.name() + "\" foi encerrada em " + account.closedOn().format(DATE));
		}
	}

	public boolean isFact() {
		return role == EntryRole.FACT;
	}

	public boolean isCounter() {
		return role == EntryRole.COUNTER;
	}

	public Entry withId(Long newId) {
		return new Entry(newId, account, amount, postedOn, status, role, channel, description, counterparty);
	}

	Entry withAmount(BigDecimal newAmount) {
		return new Entry(id, account, newAmount, postedOn, status, role, channel, description, counterparty);
	}

	Entry withStatus(EntryStatus newStatus) {
		return new Entry(id, account, amount, postedOn, newStatus, role, channel, description, counterparty);
	}
}
