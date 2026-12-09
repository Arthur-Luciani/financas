package dev.financas.insights.domain.month;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;

import org.junit.jupiter.api.Test;

import dev.financas.ledger.domain.account.AccountClass;
import dev.financas.ledger.domain.account.AccountRef;
import dev.financas.ledger.domain.account.AccountType;
import dev.financas.ledger.domain.account.SystemAccount;

/** O que entra no gasto, uma contrapartida por vez: a mesma regra do Mês e da busca sem período. */
class SpendingTest {

	private static final AccountRef MARKET = new AccountRef(10, AccountClass.EXPENSE, AccountType.CATEGORY, null);

	private static final AccountRef SALARY = new AccountRef(11, AccountClass.INCOME, AccountType.CATEGORY, null);

	private static final AccountRef SUSPENSE = new AccountRef(12, AccountClass.EQUITY, AccountType.SYSTEM,
			SystemAccount.SUSPENSE);

	@Test
	void anExpenseCountsAndTheRefundTakesOff() {
		assertThat(Spending.counts(MARKET, new BigDecimal("87.40"))).isTrue();
		assertThat(Spending.counts(MARKET, new BigDecimal("-20.00"))).as("o reembolso abate").isTrue();
	}

	@Test
	void onlyTheOutflowStillToClassifyCounts() {
		assertThat(Spending.counts(SUSPENSE, new BigDecimal("30.00"))).isTrue();
		assertThat(Spending.counts(SUSPENSE, new BigDecimal("-30.00"))).as("a entrada a classificar").isFalse();
	}

	@Test
	void anIncomeDoesNotCount() {
		assertThat(Spending.counts(SALARY, new BigDecimal("-5000.00"))).isFalse();
	}
}
