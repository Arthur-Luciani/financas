package dev.financas.sources.domain.snapshot;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Collection;
import java.util.Objects;

import dev.financas.ledger.domain.Money;
import dev.financas.ledger.domain.transaction.EntryStatus;

/**
 * Uma conta como a fonte a informou, traduzida.
 *
 * @param externalId  o id da conta na fonte
 * @param institution o banco, se a fonte informou
 * @param number      agência e número, como a fonte informou
 * @param balance     o saldo no momento do retrato, no sinal do livro; nulo se a fonte não informou
 */
public record SourceAccount(String externalId, AccountKind kind, String name, String institution, String number,
		BigDecimal balance) {

	public SourceAccount {
		if (externalId == null || externalId.isBlank()) {
			throw new IllegalArgumentException("externalId must not be blank");
		}
		Objects.requireNonNull(kind, "kind must not be null");
		balance = balance == null ? null : Money.of(balance);
	}

	/**
	 * A âncora que o saldo do retrato permite: o fim do dia anterior ao retrato, sem o que foi
	 * efetivado no dia do retrato ou depois. O saldo de "hoje" ainda muda (mais lançamentos podem
	 * chegar no mesmo dia), e uma âncora nele viraria divergência na sincronização seguinte.
	 *
	 * @param snapshotDay  o dia em que a fonte tirou o retrato
	 * @param transactions as transações que a fonte entregou no mesmo retrato (as de outras contas não
	 *                     contam)
	 * @throws IllegalStateException se a fonte não informou o saldo
	 */
	public SourceBalance anchorBefore(LocalDate snapshotDay, Collection<SourceTransaction> transactions) {
		if (balance == null) {
			throw new IllegalStateException("A fonte não informou o saldo da conta " + externalId);
		}
		BigDecimal sameDayOrLater = transactions.stream()
			.filter(tx -> tx.accountExternalId().equals(externalId))
			.filter(tx -> tx.status() == EntryStatus.POSTED)
			.filter(tx -> !tx.date().isBefore(snapshotDay))
			.map(SourceTransaction::amount)
			.reduce(Money.ZERO, BigDecimal::add);
		return new SourceBalance(snapshotDay.minusDays(1), balance.subtract(sameDayOrLater));
	}
}
