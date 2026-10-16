package dev.financas.insights.domain.recurring;

import static dev.financas.ledger.domain.Contas.propriasNaoAcompanhadas;
import static dev.financas.ledger.domain.Contas.umaCategoria;
import static dev.financas.ledger.domain.Contas.umaCategoriaDeReceita;
import static dev.financas.ledger.domain.Contas.umaCorrente;
import static dev.financas.ledger.domain.Transacoes.umaPendente;
import static dev.financas.ledger.domain.Transacoes.valor;
import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.util.List;

import org.junit.jupiter.api.Test;

import dev.financas.ledger.domain.account.Account;
import dev.financas.ledger.domain.transaction.Allocation;
import dev.financas.ledger.domain.transaction.Channel;
import dev.financas.ledger.domain.transaction.ClassificationSource;
import dev.financas.ledger.domain.transaction.Transaction;

/**
 * Quem pode ser recorrente (ADR-0007, item 2): saída do dia a dia, gasto classificado ou pendente,
 * sem extraordinário, sem transferência e sem favorecido genérico, salvo uma regra que dê nome.
 */
class RecurringCandidateTest {

	private static final LocalDate DAY = LocalDate.of(2026, 8, 10);

	private final Account corrente = umaCorrente();

	private final Account lazer = umaCategoria("Lazer");

	private Transaction spent(String amount) {
		return umaPendente(corrente, valor(amount).negate().toPlainString(), DAY).classify(lazer,
				ClassificationSource.RULE);
	}

	@Test
	void aClassifiedSpendingIsACandidateWithItsSpendingAndTheOperationDate() {
		Transaction tx = spent("55.00");

		assertThat(RecurringCandidate.of(tx, "rule:7", false, true, "Futebol")).hasValueSatisfying(candidate -> {
			assertThat(candidate.transactionId()).isEqualTo(tx.id());
			assertThat(candidate.date()).isEqualTo(DAY);
			assertThat(candidate.amount()).isEqualTo(valor("55.00"));
			assertThat(candidate.groupKey()).isEqualTo("rule:7");
			assertThat(candidate.name()).isEqualTo("Futebol");
			assertThat(candidate.channel()).as("o meio do fato").isEqualTo(Channel.PIX);
			assertThat(candidate.categoryId()).isEqualTo(lazer.id());
		});
	}

	@Test
	void aPendingOutflowIsACandidate() {
		assertThat(RecurringCandidate.of(umaPendente(corrente, "-100.00", DAY), "key:PESSOA", false, false, "Pessoa"))
			.hasValueSatisfying(candidate -> assertThat(candidate.categoryId()).as("sem categoria").isNull());
	}

	@Test
	void aSplitSpendingTakesTheCategoryOfTheLargestPart() {
		Account mercado = umaCategoria("Mercado");
		Transaction split = umaPendente(corrente, "-150.00", DAY)
			.split(List.of(new Allocation(mercado, valor("40.00")), new Allocation(lazer, valor("110.00"))),
					ClassificationSource.MANUAL);

		assertThat(RecurringCandidate.of(split, "payee:1", false, false, "Clube"))
			.hasValueSatisfying(candidate -> assertThat(candidate.categoryId()).isEqualTo(lazer.id()));
	}

	@Test
	void incomeTransfersRefundsAndExtraordinaryAreNot() {
		Transaction income = umaPendente(corrente, "4100.00", DAY).classify(umaCategoriaDeReceita("Salário"),
				ClassificationSource.AUTO);
		Transaction transfer = umaPendente(corrente, "-500.00", DAY).classify(propriasNaoAcompanhadas(),
				ClassificationSource.RULE);
		Transaction refund = umaPendente(corrente, "40.00", DAY).classify(lazer, ClassificationSource.MANUAL);
		Transaction pendingInflow = umaPendente(corrente, "40.00", DAY);

		assertThat(RecurringCandidate.of(income, "payee:1", false, false, "Empresa")).isEmpty();
		assertThat(RecurringCandidate.of(transfer, "payee:2", false, false, "Eu")).isEmpty();
		assertThat(RecurringCandidate.of(refund, "payee:3", false, false, "Loja")).isEmpty();
		assertThat(RecurringCandidate.of(pendingInflow, "payee:3", false, false, "Loja")).isEmpty();
		assertThat(RecurringCandidate.of(spent("9459.00").withExtraordinary(true), "payee:4", false, false, "Loja"))
			.isEmpty();
	}

	@Test
	void aGenericPayeeIsNotACandidateUnlessARuleNamesIt() {
		assertThat(RecurringCandidate.of(spent("30.00"), "key:PIX MARKETPLACE", true, false, "PIX MARKETPLACE"))
			.isEmpty();
		assertThat(RecurringCandidate.of(spent("30.00"), "rule:9", true, true, "Aluguel")).isPresent();
	}

	@Test
	void withoutAGroupThereIsNoCandidate() {
		assertThat(RecurringCandidate.of(spent("30.00"), null, false, false, "?")).isEmpty();
	}
}
