package dev.financas.insights.domain.account;

import static dev.financas.ledger.domain.Contas.propriasNaoAcompanhadas;
import static dev.financas.ledger.domain.Contas.umaCategoria;
import static dev.financas.ledger.domain.Contas.umaCorrente;
import static dev.financas.ledger.domain.Contas.umaPoupanca;
import static dev.financas.ledger.domain.Contas.umCartao;
import static dev.financas.ledger.domain.Transacoes.valor;
import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;

import org.junit.jupiter.api.Test;

import dev.financas.ledger.domain.account.Account;

/** Patrimônio = ativos − passivos, só das contas acompanhadas (ADR-0014, Consequências; ADR-0019). */
class NetWorthTest {

	private final Account corrente = umaCorrente();

	private final Account poupanca = umaPoupanca();

	private final Account cartao = umCartao();

	private final Account proprias = propriasNaoAcompanhadas();

	private final Account mercado = umaCategoria("Mercado");

	@Test
	void sumsTheTrackedAssetsAndSubtractsTheLiabilities() {
		NetWorth netWorth = NetWorth.of(Map.of(corrente, valor("1500.00"), poupanca, valor("3000.00"), cartao,
				valor("-420.00")));

		assertThat(netWorth.assets()).isEqualTo(valor("4500.00"));
		assertThat(netWorth.liabilities()).isEqualTo(valor("420.00"));
		assertThat(netWorth.total()).isEqualTo(valor("4080.00"));
	}

	@Test
	void untrackedOwnAccountsAndCategoriesStayOut() {
		NetWorth netWorth = NetWorth.of(Map.of(corrente, valor("1500.00"), proprias, valor("800.00"), mercado,
				valor("300.00")));

		assertThat(netWorth.total()).isEqualTo(valor("1500.00"));
		assertThat(netWorth.liabilities()).isEqualTo(valor("0.00"));
	}

	@Test
	void anOverdrawnAccountReducesTheAssets() {
		assertThat(NetWorth.of(Map.of(corrente, valor("-50.00"), poupanca, valor("30.00"))).total())
			.isEqualTo(valor("-20.00"));
	}
}
