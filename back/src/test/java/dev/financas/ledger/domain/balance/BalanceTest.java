package dev.financas.ledger.domain.balance;

import static dev.financas.ledger.domain.Contas.umCartao;
import static dev.financas.ledger.domain.Contas.umaCategoria;
import static dev.financas.ledger.domain.Contas.umaCorrente;
import static dev.financas.ledger.domain.Transacoes.umFato;
import static dev.financas.ledger.domain.Transacoes.umGasto;
import static dev.financas.ledger.domain.Transacoes.umaPendente;
import static dev.financas.ledger.domain.Transacoes.valor;
import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.util.List;

import org.junit.jupiter.api.Test;

import dev.financas.ledger.domain.account.Account;
import dev.financas.ledger.domain.account.AccountClass;
import dev.financas.ledger.domain.transaction.ClassificationSource;
import dev.financas.ledger.domain.transaction.EntryStatus;
import dev.financas.ledger.domain.transaction.Transaction;

class BalanceTest {

	private static final LocalDate D1 = LocalDate.of(2026, 8, 1);

	private static final LocalDate D2 = LocalDate.of(2026, 8, 2);

	private static final LocalDate D3 = LocalDate.of(2026, 8, 3);

	private final Account corrente = umaCorrente();

	private final Account mercado = umaCategoria("Mercado");

	@Test
	void balanceIsTheSumOfTheEntriesUpToTheDate() {
		List<Transaction> txs = List.of(umaPendente(corrente, "1000.00", D1), umaPendente(corrente, "-87.40", D2),
				umaPendente(corrente, "-12.60", D3));

		assertThat(Balance.of(corrente.id(), txs, D1, BalanceMode.POSTED)).isEqualTo(valor("1000.00"));
		assertThat(Balance.of(corrente.id(), txs, D2, BalanceMode.POSTED)).isEqualTo(valor("912.60"));
		assertThat(Balance.of(corrente.id(), txs, D3, BalanceMode.POSTED)).isEqualTo(valor("900.00"));
		assertThat(Balance.of(corrente.id(), txs, D1.minusDays(1), BalanceMode.POSTED)).isEqualTo(valor("0.00"));
	}

	@Test
	void postedLeavesPendingOutAndRemovedNeverCounts() {
		List<Transaction> txs = List.of(umaPendente(corrente, "1000.00", D1),
				umaPendente(umFato(corrente, "-50.00", D2, EntryStatus.PENDING)),
				umaPendente(umFato(corrente, "-30.00", D2, EntryStatus.REMOVED)));

		assertThat(Balance.of(corrente.id(), txs, D3, BalanceMode.POSTED)).isEqualTo(valor("1000.00"));
		assertThat(Balance.of(corrente.id(), txs, D3, BalanceMode.WITH_PENDING)).isEqualTo(valor("950.00"));
	}

	@Test
	void categoryBalanceIsTheSumOfItsCounters() {
		List<Transaction> txs = List.of(umGasto(corrente, "87.40", mercado), umGasto(corrente, "12.60", mercado),
				umaPendente(corrente, "20.00").classify(mercado, ClassificationSource.MANUAL));

		assertThat(Balance.of(mercado.id(), txs, LocalDate.of(2099, 1, 1), BalanceMode.POSTED))
			.isEqualTo(valor("80.00"));
	}

	@Test
	void liabilityBalanceIsNegativeInTheLedgerAndShownPositive() {
		Account cartao = umCartao();
		List<Transaction> txs = List.of(umGasto(cartao, "120.00", umaCategoria("Restaurantes")));

		var balance = Balance.of(cartao.id(), txs, LocalDate.of(2099, 1, 1), BalanceMode.POSTED);

		assertThat(balance).isEqualTo(valor("-120.00"));
		assertThat(AccountClass.LIABILITY.toNormal(balance)).isEqualTo(valor("120.00"));
	}

	@Test
	void eachEntryCountsOnItsOwnDate() {
		Transaction sent = umaPendente(corrente, "-22.57", D1);
		Transaction returned = umaPendente(corrente, "22.57", D3);
		List<Transaction> txs = List.of(sent.join(returned, ClassificationSource.AUTO));

		assertThat(Balance.of(corrente.id(), txs, D2, BalanceMode.POSTED)).isEqualTo(valor("-22.57"));
		assertThat(Balance.of(corrente.id(), txs, D3, BalanceMode.POSTED)).isEqualTo(valor("0.00"));
	}
}
