package dev.financas.ledger.domain;

import static dev.financas.ledger.domain.Contas.umDevedor;
import static dev.financas.ledger.domain.Contas.umaCategoria;
import static dev.financas.ledger.domain.Contas.umaCorrente;
import static dev.financas.ledger.domain.Transacoes.DIA;
import static dev.financas.ledger.domain.Transacoes.umaPendente;
import static dev.financas.ledger.domain.Transacoes.valor;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

import net.jqwik.api.Arbitraries;
import net.jqwik.api.Arbitrary;
import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.Provide;

import org.junit.jupiter.api.Test;

import dev.financas.ledger.domain.account.Account;
import dev.financas.ledger.domain.balance.Balance;
import dev.financas.ledger.domain.balance.BalanceMode;
import dev.financas.ledger.domain.transaction.Allocation;
import dev.financas.ledger.domain.transaction.ClassificationSource;
import dev.financas.ledger.domain.transaction.Entry;
import dev.financas.ledger.domain.transaction.Transaction;

/** O racha (ADR-0048) é um {@code split}: soma zero e o saldo do devedor é a soma das partes dele. */
class SplitBillPropertyTest {

	private final Account corrente = umaCorrente();

	private final Account comida = umaCategoria("Comida");

	@Test
	void refusesPartsThatDoNotAddUpToTheTotal() {
		Transaction tx = umaPendente(corrente, "-100.00");
		List<Allocation> parts = List.of(new Allocation(comida, valor("40.00")),
				new Allocation(umDevedor("Ana"), valor("59.99")));

		assertThatThrownBy(() -> tx.split(parts, ClassificationSource.MANUAL))
			.isInstanceOf(IllegalArgumentException.class)
			.hasMessage("A divisão soma 99.99 e deveria somar 100.00");
	}

	@Property
	void anyDivisionInPositivePartsSumsToZeroAndTheDebtorOwesTheirParts(@ForAll("cents") List<Integer> cents) {
		Account ana = umDevedor("Ana");
		Account bruno = umDevedor("Bruno");
		int total = cents.stream().mapToInt(Integer::intValue).sum();
		Transaction tx = umaPendente(corrente, "-" + money(total));
		List<Allocation> parts = new ArrayList<>();
		parts.add(new Allocation(comida, money(cents.get(0))));
		parts.add(new Allocation(ana, money(cents.get(1))));
		parts.add(new Allocation(bruno, money(cents.get(2))));

		Transaction divided = tx.split(parts, ClassificationSource.MANUAL);

		BigDecimal sum = divided.entries().stream().map(Entry::amount).reduce(BigDecimal.ZERO, BigDecimal::add);
		assertThat(sum).isEqualByComparingTo(BigDecimal.ZERO);
		assertThat(Balance.of(ana.id(), List.of(divided), DIA.plusYears(1), BalanceMode.WITH_PENDING))
			.isEqualByComparingTo(money(cents.get(1)));
		assertThat(Balance.of(bruno.id(), List.of(divided), DIA.plusYears(1), BalanceMode.WITH_PENDING))
			.isEqualByComparingTo(money(cents.get(2)));
	}

	@Provide
	Arbitrary<List<Integer>> cents() {
		return Arbitraries.integers().between(1, 500_000).list().ofSize(3);
	}

	private static BigDecimal money(int cents) {
		return BigDecimal.valueOf(cents, 2);
	}
}
