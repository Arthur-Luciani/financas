package dev.financas.sources.domain.snapshot;

import static dev.financas.sources.domain.Registros.pendente;
import static dev.financas.sources.domain.Registros.umaDaFonte;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import org.junit.jupiter.api.Test;

import dev.financas.ledger.domain.balance.DateRange;
import dev.financas.ledger.domain.transaction.EntryStatus;
import dev.financas.ledger.domain.transaction.Channel;

/** A âncora do retrato e a janela da sincronização. */
class SnapshotTest {

	private static final LocalDate HOJE = LocalDate.of(2026, 8, 5);

	private static SourceAccount corrente(String saldo) {
		return new SourceAccount("conta-1", AccountKind.CHECKING, "Conta Corrente", "Santander", "0001/12345-6",
				new BigDecimal(saldo));
	}

	@Test
	void theAnchorIsTheEndOfTheDayBeforeTheSnapshotWithoutWhatWasPostedOnTheDay() {
		List<SourceTransaction> transacoes = List.of(umaDaFonte("t1", "-30.00", HOJE), umaDaFonte("t2", "100.00", HOJE),
				umaDaFonte("t3", "-50.00", HOJE.minusDays(1)));

		SourceBalance ancora = corrente("1000.00").anchorBefore(HOJE, transacoes);

		assertThat(ancora).isEqualTo(new SourceBalance(HOJE.minusDays(1), new BigDecimal("930.00")));
	}

	@Test
	void pendingTransactionsAreNotInTheBalance() {
		SourceBalance ancora = corrente("1000.00").anchorBefore(HOJE, List.of(pendente(umaDaFonte("t1", "-30.00", HOJE))));

		assertThat(ancora.balance()).isEqualByComparingTo("1000.00");
	}

	@Test
	void transactionsDatedAfterTheSnapshotDayAreAlsoTakenOut() {
		SourceBalance ancora = corrente("1000.00").anchorBefore(HOJE, List.of(umaDaFonte("t1", "-30.00", HOJE.plusDays(1))));

		assertThat(ancora.balance()).isEqualByComparingTo("1030.00");
	}

	@Test
	void withoutTransactionsOnTheDayTheBalanceIsTheOneOfTheDayBefore() {
		SourceBalance ancora = corrente("1000.00").anchorBefore(HOJE, List.of());

		assertThat(ancora).isEqualTo(new SourceBalance(HOJE.minusDays(1), new BigDecimal("1000.00")));
	}

	@Test
	void transactionsOfOtherAccountsDoNotCount() {
		SourceTransaction outra = new SourceTransaction("t1", null, "conta-2", new BigDecimal("-30.00"), HOJE,
				dev.financas.ledger.domain.transaction.EntryStatus.POSTED, null, null, null, null);

		assertThat(corrente("1000.00").anchorBefore(HOJE, List.of(outra)).balance()).isEqualByComparingTo("1000.00");
	}

	@Test
	void anAccountWithoutBalanceHasNoAnchor() {
		SourceAccount semSaldo = new SourceAccount("conta-1", AccountKind.CHECKING, "Conta", null, null, null);

		assertThatThrownBy(() -> semSaldo.anchorBefore(HOJE, List.of())).isInstanceOf(IllegalStateException.class);
	}

	@Test
	void theFirstSyncReadsTwelveMonths() {
		SyncWindow janela = SyncWindow.first(HOJE, null);

		assertThat(janela.from()).isEqualTo(LocalDate.of(2025, 8, 5));
	}

	@Test
	void theFirstSyncStartsAtTheHistoryStartWhenItIsInsideTheTwelveMonths() {
		assertThat(SyncWindow.first(HOJE, LocalDate.of(2026, 1, 1)).from()).isEqualTo(LocalDate.of(2026, 1, 1));
		assertThat(SyncWindow.first(HOJE, LocalDate.of(2020, 1, 1)).from()).as("a fonte não libera mais que 12 meses")
			.isEqualTo(LocalDate.of(2025, 8, 5));
	}

	@Test
	void whatIsDatedBeforeTheHistoryStartStaysOut() {
		LocalDate inicio = LocalDate.of(2026, 1, 1);

		assertThat(SyncWindow.withinHistory(LocalDate.of(2025, 12, 31), inicio)).isFalse();
		assertThat(SyncWindow.withinHistory(inicio, inicio)).isTrue();
		assertThat(SyncWindow.withinHistory(LocalDate.of(2025, 12, 31), null)).as("sem início, tudo entra").isTrue();
	}

	@Test
	void laterSyncsReadThirtyDaysOrSinceTheOldestOpenPending() {
		assertThat(SyncWindow.next(HOJE, null).from()).isEqualTo(HOJE.minusDays(30));
		assertThat(SyncWindow.next(HOJE, HOJE.minusDays(45)).from()).as("um dia antes do pendente")
			.isEqualTo(HOJE.minusDays(46));
		assertThat(SyncWindow.next(HOJE, HOJE.minusDays(3)).from()).isEqualTo(HOJE.minusDays(30));
	}

	@Test
	void theOldestOpenPendingCanStillDisappearOrBePosted() {
		LocalDate pendente = HOJE.minusDays(45);

		DateRange remocao = SyncWindow.next(HOJE, pendente).removalRange();

		assertThat(remocao.from()).isBeforeOrEqualTo(pendente);
	}

	@Test
	void onlyWhatIsSafelyInsideTheWindowCanHaveDisappeared() {
		DateRange remocao = SyncWindow.next(HOJE, null).removalRange();

		assertThat(remocao.from()).as("a borda pode ter vindo em outro fuso").isEqualTo(HOJE.minusDays(29));
		assertThat(remocao.to()).isEqualTo(LocalDate.MAX);
	}

	@Test
	void blankOptionalTextBecomesNullAndTheRestIsStripped() {
		SourceTransaction tx = new SourceTransaction("t1", "  ", "conta-1", new BigDecimal("-10.00"), HOJE,
				EntryStatus.POSTED, Channel.PIX, "   ", null, "  ");
		SourceTransaction stripped = new SourceTransaction("t1", " p1 ", "conta-1", new BigDecimal("-10.00"), HOJE,
				EntryStatus.POSTED, Channel.PIX, " PIX ", null, " oi ");

		assertThat(tx.providerId()).isNull();
		assertThat(tx.description()).isNull();
		assertThat(tx.suggestedNote()).isNull();
		assertThat(stripped.providerId()).isEqualTo("p1");
		assertThat(stripped.description()).isEqualTo("PIX");
		assertThat(stripped.suggestedNote()).isEqualTo("oi");
	}
}
