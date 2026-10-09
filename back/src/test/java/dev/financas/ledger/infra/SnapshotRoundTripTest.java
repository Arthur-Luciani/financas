package dev.financas.ledger.infra;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import org.junit.jupiter.api.Test;

import dev.financas.boot.support.TestDatabase;
import dev.financas.ledger.domain.Contas;
import dev.financas.ledger.domain.Transacoes;
import dev.financas.ledger.domain.account.Account;
import dev.financas.ledger.domain.transaction.Channel;
import dev.financas.ledger.domain.transaction.ClassificationSource;
import dev.financas.ledger.domain.transaction.CounterpartyAccount;
import dev.financas.ledger.domain.transaction.Entry;
import dev.financas.ledger.domain.transaction.EntryStatus;
import dev.financas.ledger.domain.transaction.PersonType;
import dev.financas.ledger.domain.transaction.ReportedCounterparty;
import dev.financas.ledger.domain.transaction.Transaction;
import dev.financas.ledger.infra.account.TrackedAccounts;
import dev.financas.ledger.infra.transaction.TrackedTransactions;

/**
 * A fotografia do histórico ida e volta devolve um estado igual: o desfazer compara o estado atual
 * com o "depois" lido da fotografia, e um campo perdido seria um conflito falso.
 */
class SnapshotRoundTripTest {

	private final TrackedTransactions transactions = new TrackedTransactions(null, null, TestDatabase.JSON);

	private final TrackedAccounts accounts = new TrackedAccounts(null, null, null, TestDatabase.JSON);

	@Test
	void aTransactionWithEverythingComesBackEqual() {
		Account checking = Contas.umaCorrente();
		Account market = Contas.umaCategoria("Mercado");
		ReportedCounterparty counterparty = new ReportedCounterparty("Mercado Bom Preço", "12.345.678/0001-90",
				PersonType.COMPANY, new CounterpartyAccount("033", null, "12345-6"));
		Entry fact = Entry.fact(checking, new BigDecimal("-1000.00"), LocalDate.of(2026, 8, 5), EntryStatus.PENDING,
				Channel.DEBIT, "COMPRA", counterparty).withId(11L);
		Transaction tx = Transaction.pending(LocalDate.of(2026, 8, 4), fact, Transacoes.A_CLASSIFICAR)
			.classify(market, ClassificationSource.RULE)
			.withId(7L)
			.withTitle("Mercado")
			.withNote("semana")
			.withExtraordinary(true);

		assertThat(transactions.fromSnapshot(transactions.toSnapshot(tx))).isEqualTo(tx);
	}

	@Test
	void aJoinedTransactionWithoutDecisionsComesBackEqual() {
		Transaction out = Transacoes.umaPendente(Contas.umaCorrente(), "-500.00");
		Transaction in = Transacoes.umaPendente(Contas.umaPoupanca(), "500.00");
		Transaction joined = out.join(in, ClassificationSource.MANUAL);

		assertThat(transactions.fromSnapshot(transactions.toSnapshot(joined))).isEqualTo(joined);
	}

	@Test
	void everyKindOfAccountComesBackEqual() {
		Account parent = Contas.umaCategoria("Lazer");
		for (Account account : List.of(Contas.umaCorrente(), Contas.umCartao(), parent,
				Contas.umaSubcategoria(parent, "Futebol").archive(), Contas.aClassificar(),
				Contas.propriasNaoAcompanhadas(), Contas.umaPoupanca().close(LocalDate.of(2026, 9, 30)))) {
			assertThat(accounts.fromSnapshot(accounts.toSnapshot(account))).as(account.name()).isEqualTo(account);
		}
	}
}
