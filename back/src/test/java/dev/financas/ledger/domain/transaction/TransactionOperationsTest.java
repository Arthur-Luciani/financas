package dev.financas.ledger.domain.transaction;

import static dev.financas.ledger.domain.Contas.umaCategoria;
import static dev.financas.ledger.domain.Contas.umaCorrente;
import static dev.financas.ledger.domain.Contas.umaPoupanca;
import static dev.financas.ledger.domain.Transacoes.A_CLASSIFICAR;
import static dev.financas.ledger.domain.Transacoes.DIA;
import static dev.financas.ledger.domain.Transacoes.umFato;
import static dev.financas.ledger.domain.Transacoes.umGasto;
import static dev.financas.ledger.domain.Transacoes.umaPendente;
import static dev.financas.ledger.domain.Transacoes.valor;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicLong;

import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import dev.financas.ledger.domain.Contas;
import dev.financas.ledger.domain.account.Account;
import dev.financas.ledger.domain.account.SystemAccount;

class TransactionOperationsTest {

	private final Account corrente = umaCorrente();

	private final Account poupanca = umaPoupanca();

	private final Account mercado = umaCategoria("Mercado");

	private final Account limpeza = umaCategoria("Limpeza");

	@Nested
	class Classify {

		@Test
		void replacesSuspenseWithTheCategory() {
			Transaction pending = umaPendente(corrente, "-87.40").withTitle("Primor");

			Transaction tx = pending.classify(mercado, ClassificationSource.RULE);

			assertThat(tx.isPending()).isFalse();
			assertThat(tx.source()).isEqualTo(ClassificationSource.RULE);
			assertThat(tx.counters()).singleElement().satisfies(counter -> {
				assertThat(counter.account().id()).isEqualTo(mercado.id());
				assertThat(counter.amount()).isEqualTo(valor("87.40"));
				assertThat(counter.postedOn()).isEqualTo(tx.date());
			});
			assertThat(tx.facts()).isEqualTo(pending.facts());
			assertThat(tx.title()).isEqualTo("Primor");
			assertThat(tx.id()).isEqualTo(pending.id());
		}

		@Test
		void replacesTheCurrentCategory() {
			Transaction tx = umGasto(corrente, "87.40", mercado).classify(limpeza, ClassificationSource.MANUAL);

			assertThat(tx.counters()).singleElement()
				.satisfies(counter -> assertThat(counter.account().id()).isEqualTo(limpeza.id()));
			assertThat(tx.source()).isEqualTo(ClassificationSource.MANUAL);
		}

		@Test
		void replacesAllCountersOfASplit() {
			Transaction split = umaPendente(corrente, "-100.00").split(
					List.of(new Allocation(mercado, valor("60.00")), new Allocation(limpeza, valor("40.00"))),
					ClassificationSource.MANUAL);

			Transaction tx = split.classify(mercado, ClassificationSource.MANUAL);

			assertThat(tx.counters()).singleElement().satisfies(counter -> assertThat(counter.amount()).isEqualTo(valor("100.00")));
		}

		@Test
		void refusesSuspense() {
			Transaction tx = umaPendente(corrente, "-10.00");
			assertThatThrownBy(() -> tx.classify(A_CLASSIFICAR, ClassificationSource.MANUAL))
				.isInstanceOf(IllegalArgumentException.class);
		}

		@Test
		void refusesAnArchivedCategory() {
			Transaction tx = umaPendente(corrente, "-10.00");
			Account archived = mercado.archive();
			assertThatThrownBy(() -> tx.classify(archived, ClassificationSource.MANUAL))
				.isInstanceOf(IllegalStateException.class)
				.hasMessage("\"Mercado\" está arquivada");
		}

		@Test
		void keepsTheArchivedCategoryItIsAlreadyIn() {
			Transaction tx = umaPendente(corrente, "-10.00").classify(mercado, ClassificationSource.RULE)
				.withExtraordinary(true);

			Transaction again = tx.classify(mercado.archive(), ClassificationSource.RULE).withExtraordinary(false);

			assertThat(again.counters()).singleElement()
				.satisfies(counter -> assertThat(counter.account().id()).isEqualTo(mercado.id()));
			assertThat(again.extraordinary()).isFalse();
			// a divisão que passa por ela, não
			Transaction split = umaPendente(corrente, "-10.00").classify(mercado, ClassificationSource.MANUAL);
			assertThatThrownBy(() -> split.split(List.of(new Allocation(mercado.archive(), valor("10.00"))),
					ClassificationSource.MANUAL))
				.isInstanceOf(IllegalStateException.class);
		}

		@Test
		void refusesAnAccountClosedBeforeTheDate() {
			Transaction tx = umaPendente(corrente, "-10.00");
			Account closed = poupanca.close(DIA.minusDays(1));
			assertThatThrownBy(() -> tx.classify(closed, ClassificationSource.MANUAL))
				.isInstanceOf(IllegalArgumentException.class);
		}

		@Test
		void refusesTheAccountOfAFact() {
			Transaction tx = umaPendente(corrente, "-10.00");
			assertThatThrownBy(() -> tx.classify(corrente, ClassificationSource.MANUAL))
				.isInstanceOf(IllegalArgumentException.class);
		}

		@Test
		void ruleOrAutoNeverOverwritesAManualClassification() {
			Transaction manual = umGasto(corrente, "10.00", mercado);

			assertThatThrownBy(() -> manual.classify(limpeza, ClassificationSource.RULE))
				.isInstanceOf(IllegalStateException.class)
				.hasMessage("Classificação manual não é sobrescrita por regra nem pelo automático");
			assertThatThrownBy(() -> manual.split(List.of(new Allocation(limpeza, valor("10.00"))),
					ClassificationSource.AUTO))
				.isInstanceOf(IllegalStateException.class);
			assertThat(manual.classify(limpeza, ClassificationSource.MANUAL).counters().getFirst().account().id())
				.isEqualTo(limpeza.id());
		}

		@Test
		void ruleReplacesAnAutoClassification() {
			Transaction auto = umaPendente(corrente, "-10.00").classify(mercado, ClassificationSource.AUTO);
			assertThat(auto.classify(limpeza, ClassificationSource.RULE).source()).isEqualTo(ClassificationSource.RULE);
		}

		@Test
		void factsThatCancelOutHaveNothingToClassify() {
			Transaction transfer = umaPendente(corrente, "-500.00").join(umaPendente(poupanca, "500.00"),
					ClassificationSource.MANUAL);

			assertThatThrownBy(() -> transfer.classify(mercado, ClassificationSource.MANUAL))
				.isInstanceOf(IllegalStateException.class)
				.hasMessage("Os lançamentos de fato se anulam: não há o que classificar");
			assertThatThrownBy(() -> transfer.split(List.of(new Allocation(mercado, valor("1.00"))),
					ClassificationSource.MANUAL))
				.isInstanceOf(IllegalStateException.class);
		}

		@Test
		void needsASource() {
			Transaction tx = umaPendente(corrente, "-10.00");
			assertThatThrownBy(() -> tx.classify(mercado, null)).isInstanceOf(NullPointerException.class);
		}
	}

	@Nested
	class Split {

		@Test
		void severalCountersThatBalanceTheFacts() {
			Transaction tx = umaPendente(corrente, "-100.00").split(
					List.of(new Allocation(mercado, valor("60.00")), new Allocation(limpeza, valor("40.00"))),
					ClassificationSource.MANUAL);

			assertThat(tx.counters()).extracting(e -> e.account().id(), Entry::amount)
				.containsExactly(tuple(mercado.id(), valor("60.00")),
						tuple(limpeza.id(), valor("40.00")));
			assertThat(tx.isPending()).isFalse();
		}

		@Test
		void refusesAllocationsThatDoNotBalance() {
			Transaction tx = umaPendente(corrente, "-100.00");
			assertThatThrownBy(() -> tx.split(
					List.of(new Allocation(mercado, valor("60.00")), new Allocation(limpeza, valor("30.00"))),
					ClassificationSource.MANUAL))
				.isInstanceOf(IllegalArgumentException.class)
				.hasMessage("A divisão soma 90.00 e deveria somar 100.00");
		}

		@Test
		void refusesTheSameAccountTwice() {
			Transaction tx = umaPendente(corrente, "-100.00");
			assertThatThrownBy(() -> tx.split(
					List.of(new Allocation(mercado, valor("60.00")), new Allocation(mercado, valor("40.00"))),
					ClassificationSource.MANUAL))
				.isInstanceOf(IllegalArgumentException.class);
		}

		@Test
		void refusesSuspenseInTheSplit() {
			Transaction tx = umaPendente(corrente, "-100.00");
			assertThatThrownBy(() -> tx.split(
					List.of(new Allocation(mercado, valor("60.00")), new Allocation(A_CLASSIFICAR, valor("40.00"))),
					ClassificationSource.MANUAL))
				.isInstanceOf(IllegalArgumentException.class);
		}

		@Test
		void refusesAnEmptySplit() {
			Transaction tx = umaPendente(corrente, "-100.00");
			assertThatThrownBy(() -> tx.split(List.of(), ClassificationSource.MANUAL))
				.isInstanceOf(IllegalArgumentException.class);
		}
	}

	@Nested
	class Join {

		@Test
		void dropsTheSuspenseCountersAndKeepsBothFacts() {
			Transaction sent = umaPendente(corrente, "-22.57", LocalDate.of(2026, 8, 5));
			Transaction returned = umaPendente(corrente, "22.57", LocalDate.of(2026, 8, 7));

			Transaction tx = returned.join(sent, ClassificationSource.AUTO);

			assertThat(tx.entries()).containsExactlyInAnyOrderElementsOf(
					List.of(sent.facts().getFirst(), returned.facts().getFirst()));
			assertThat(tx.isPending()).isFalse();
			assertThat(tx.source()).isEqualTo(ClassificationSource.AUTO);
			assertThat(tx.date()).isEqualTo(LocalDate.of(2026, 8, 5));
			assertThat(tx.id()).isEqualTo(returned.id());
		}

		@Test
		void transferBetweenTwoAccounts() {
			Transaction out = umaPendente(corrente, "-500.00");
			Transaction in = umaPendente(poupanca, "500.00");

			Transaction tx = out.join(in, ClassificationSource.MANUAL);

			assertThat(tx.facts()).extracting(e -> e.account().id()).containsExactly(corrente.id(), poupanca.id());
			assertThat(tx.counters()).isEmpty();
		}

		@Test
		void refusesWhenTheResultDoesNotBalance() {
			Transaction a = umaPendente(corrente, "-50.00");
			Transaction b = umaPendente(corrente, "20.00");

			assertThatThrownBy(() -> a.join(b, ClassificationSource.MANUAL))
				.isInstanceOf(IllegalArgumentException.class)
				.hasMessage("As transações não se anulam: juntas somam -30.00");
		}

		@Test
		void keepsTheCountersThatAreNotSuspense() {
			Entry purchase = umFato(corrente, "-100.00", DIA);
			Transaction partly = new Transaction(1L, DIA,
					List.of(purchase, Entry.counter(mercado.ref(), valor("60.00"), DIA, EntryStatus.POSTED),
							Entry.counter(A_CLASSIFICAR.ref(), valor("40.00"), DIA, EntryStatus.POSTED)),
					null, null, false, ClassificationSource.MANUAL);
			Transaction refund = umaPendente(corrente, "40.00", DIA.plusDays(2));

			Transaction tx = partly.join(refund, ClassificationSource.MANUAL);

			assertThat(tx.entries()).hasSize(3);
			assertThat(tx.counters()).singleElement()
				.satisfies(counter -> assertThat(counter.account().id()).isEqualTo(mercado.id()));
		}

		@Test
		void keepsTheDecisionsOfThisFilledByTheOther() {
			Transaction a = umaPendente(corrente, "-22.57").withNote("devolvido");
			Transaction b = umaPendente(corrente, "22.57").withTitle("Pix devolvido").withExtraordinary(true);

			Transaction tx = a.join(b, ClassificationSource.AUTO);

			assertThat(tx.title()).isEqualTo("Pix devolvido");
			assertThat(tx.note()).isEqualTo("devolvido");
			assertThat(tx.extraordinary()).isTrue();
		}

		@Test
		void refusesToJoinWithItself() {
			Transaction a = umaPendente(corrente, "-22.57");
			assertThatThrownBy(() -> a.join(a, ClassificationSource.AUTO)).isInstanceOf(IllegalArgumentException.class);
		}

		@Test
		void theClassificationOfTheAppGivesWayToTheJoin() {
			// a entrada na poupança chegou e o automático a pôs em Receitas; o usuário junta com a saída
			Transaction out = umaPendente(corrente, "-500.00");
			Transaction in = umaPendente(poupanca, "500.00").classify(Contas.umaCategoriaDeReceita("Receitas"),
					ClassificationSource.AUTO);

			Transaction tx = out.join(in, ClassificationSource.MANUAL);

			assertThat(tx.counters()).isEmpty();
			assertThat(tx.natures()).extracting(NaturePart::nature).containsExactly(Nature.TRANSFER);
		}

		@Test
		void aManualClassificationDoesNotGiveWay() {
			Transaction out = umaPendente(corrente, "-500.00");
			Transaction in = umaPendente(poupanca, "500.00").classify(Contas.umaCategoriaDeReceita("Salário"),
					ClassificationSource.MANUAL);

			assertThatThrownBy(() -> out.join(in, ClassificationSource.MANUAL))
				.isInstanceOf(IllegalArgumentException.class);
		}

		@Test
		void theFactThatArrivesReplacesTheProvisionalCounterInItsAccount() {
			// a saída já foi classificada à mão como transferência para a poupança
			Transaction out = umaPendente(corrente, "-500.00").classify(poupanca, ClassificationSource.MANUAL);
			Transaction arrived = umaPendente(poupanca, "500.00", DIA.plusDays(1));

			Transaction tx = out.join(arrived, ClassificationSource.MANUAL);

			assertThat(tx.entries()).containsExactly(out.facts().getFirst(), arrived.facts().getFirst());
			assertThat(tx.counters()).isEmpty();
			assertThat(tx.natures()).extracting(NaturePart::nature).containsExactly(Nature.TRANSFER);
		}

		@Test
		void theFactReplacesTheCounterWhicheverSideIsJoined() {
			Transaction out = umaPendente(corrente, "-500.00").classify(poupanca, ClassificationSource.MANUAL);
			Transaction arrived = umaPendente(poupanca, "500.00", DIA.plusDays(1));

			Transaction tx = arrived.join(out, ClassificationSource.MANUAL);

			assertThat(tx.facts()).hasSize(2);
			assertThat(tx.counters()).isEmpty();
			assertThat(tx.id()).isEqualTo(arrived.id());
		}

		@Test
		void aFactAndACounterOfTheSameMovementAreNeverBothKept() {
			// a saída classificada à mão como transferência para a poupança, e o lado da poupança
			// classificado à mão como receita: juntas, a poupança contaria em dobro
			Transaction out = umaPendente(corrente, "-100.00").classify(poupanca, ClassificationSource.MANUAL);
			Transaction in = umaPendente(poupanca, "100.00").classify(Contas.umaCategoriaDeReceita("Salário"),
					ClassificationSource.MANUAL);

			assertThatThrownBy(() -> out.join(in, ClassificationSource.MANUAL))
				.isInstanceOf(IllegalArgumentException.class)
				.hasMessage("As transações não se anulam: juntas somam -100.00");
		}

		@Test
		void aCounterOfAnotherAmountIsNotReplaced() {
			Transaction out = umaPendente(corrente, "-500.00").classify(poupanca, ClassificationSource.MANUAL);
			Transaction arrived = umaPendente(poupanca, "400.00", DIA.plusDays(1));

			assertThatThrownBy(() -> out.join(arrived, ClassificationSource.MANUAL))
				.isInstanceOf(IllegalArgumentException.class)
				.hasMessage("As transações não se anulam: juntas somam 400.00");
		}
	}

	@Nested
	class Release {

		@Test
		void theUserHandsAManualClassificationBackToTheApp() {
			Transaction manual = umGasto(corrente, "55.00", mercado).withExtraordinary(true).withNote("pelada");

			Transaction tx = manual.release(A_CLASSIFICAR);

			assertThat(tx.isPending()).isTrue();
			assertThat(tx.source()).isNull();
			assertThat(tx.extraordinary()).isFalse();
			assertThat(tx.note()).isEqualTo("pelada");
			assertThat(tx.facts()).isEqualTo(manual.facts());
		}

		@Test
		void aPendingTransactionStaysAsItIs() {
			Transaction pending = umaPendente(corrente, "-10.00");
			assertThat(pending.release(A_CLASSIFICAR)).isSameAs(pending);
		}

		@Test
		void onlyTheSuspenseAccountReceivesWhatIsReleased() {
			Transaction manual = umGasto(corrente, "55.00", mercado);
			Transaction pending = umaPendente(corrente, "-10.00");

			assertThatThrownBy(() -> manual.release(mercado)).isInstanceOf(IllegalArgumentException.class);
			assertThatThrownBy(() -> pending.release(mercado)).isInstanceOf(IllegalArgumentException.class);
		}

		@Test
		void factsThatCancelOutAreNotReleased() {
			Transaction reversal = umaPendente(corrente, "-22.57").join(umaPendente(corrente, "22.57"),
					ClassificationSource.MANUAL);
			assertThatThrownBy(() -> reversal.release(A_CLASSIFICAR)).isInstanceOf(IllegalStateException.class);
		}
	}

	@Nested
	class Unclassify {

		@Test
		void ruleClassificationGoesBackToSuspense() {
			Transaction classified = umaPendente(corrente, "-87.40").withTitle("Primor")
				.classify(mercado, ClassificationSource.RULE)
				.withExtraordinary(true);

			Transaction tx = classified.unclassify(A_CLASSIFICAR);

			assertThat(tx.isPending()).isTrue();
			assertThat(tx.source()).isNull();
			assertThat(tx.extraordinary()).isFalse();
			assertThat(tx.counters()).singleElement().satisfies(counter -> {
				assertThat(counter.account().id()).isEqualTo(A_CLASSIFICAR.id());
				assertThat(counter.amount()).isEqualTo(valor("87.40"));
			});
			assertThat(tx.facts()).isEqualTo(classified.facts());
			assertThat(tx.title()).isEqualTo("Primor");
			assertThat(tx.id()).isEqualTo(classified.id());
		}

		@Test
		void autoSplitGoesBackToASingleSuspenseCounter() {
			Transaction split = umaPendente(corrente, "-100.00").split(
					List.of(new Allocation(mercado, valor("60.00")), new Allocation(limpeza, valor("40.00"))),
					ClassificationSource.AUTO);

			assertThat(split.unclassify(A_CLASSIFICAR).counters()).singleElement()
				.satisfies(counter -> assertThat(counter.amount()).isEqualTo(valor("100.00")));
		}

		@Test
		void manualClassificationIsNeverUndoneByTheApp() {
			Transaction manual = umGasto(corrente, "10.00", mercado);
			assertThatThrownBy(() -> manual.unclassify(A_CLASSIFICAR))
				.isInstanceOf(IllegalStateException.class)
				.hasMessage("Classificação manual não volta a pendente sozinha");
		}

		@Test
		void aPendingTransactionHasNothingToUndo() {
			Transaction pending = umaPendente(corrente, "-10.00");
			assertThatThrownBy(() -> pending.unclassify(A_CLASSIFICAR))
				.isInstanceOf(IllegalStateException.class)
				.hasMessage("A transação já está pendente");
		}

		@Test
		void factsThatCancelOutDoNotGoBackToPending() {
			Transaction reversal = umaPendente(corrente, "-22.57").join(umaPendente(corrente, "22.57"),
					ClassificationSource.AUTO);
			assertThatThrownBy(() -> reversal.unclassify(A_CLASSIFICAR))
				.isInstanceOf(IllegalStateException.class)
				.hasMessage("Os lançamentos de fato se anulam: não há o que classificar");
		}

		@Test
		void needsTheSuspenseAccount() {
			Transaction tx = umaPendente(corrente, "-10.00").classify(mercado, ClassificationSource.RULE);
			assertThatThrownBy(() -> tx.unclassify(mercado)).isInstanceOf(IllegalArgumentException.class);
		}
	}

	@Nested
	class Separate {

		@Test
		void eachFactBecomesAPendingTransaction() {
			Transaction sent = umaPendente(corrente, "-22.57", LocalDate.of(2026, 8, 5));
			Transaction returned = umaPendente(corrente, "22.57", LocalDate.of(2026, 8, 7));
			Transaction joined = sent.join(returned, ClassificationSource.AUTO).withTitle("Estorno");

			List<Transaction> parts = joined.separate(A_CLASSIFICAR);

			assertThat(parts).hasSize(2).allMatch(Transaction::isPending);
			assertThat(parts).extracting(Transaction::facts)
				.containsExactly(sent.facts(), returned.facts());
			assertThat(parts).extracting(Transaction::date)
				.containsExactly(LocalDate.of(2026, 8, 5), LocalDate.of(2026, 8, 7));
			assertThat(parts.get(0).id()).isEqualTo(joined.id());
			assertThat(parts.get(1).id()).isNull();
			assertThat(parts).allSatisfy(part -> {
				assertThat(part.title()).isNull();
				assertThat(part.source()).isNull();
			});
		}

		@Test
		void needsTwoFacts() {
			Transaction tx = umaPendente(corrente, "-10.00");
			assertThatThrownBy(() -> tx.separate(A_CLASSIFICAR))
				.isInstanceOf(IllegalStateException.class)
				.hasMessage("Só se separa uma transação com dois ou mais lançamentos de fato");
		}

		@Test
		void needsTheSuspenseAccount() {
			Transaction joined = umaPendente(corrente, "-1.00").join(umaPendente(corrente, "1.00"),
					ClassificationSource.AUTO);
			assertThatThrownBy(() -> joined.separate(mercado)).isInstanceOf(IllegalArgumentException.class);
		}
	}

	@Nested
	class ReviseFact {

		@Test
		void counterFollowsTheNewAmount() {
			Transaction tx = umGasto(corrente, "49.90", mercado).withTitle("Padaria");
			Entry fact = tx.facts().getFirst();

			Transaction revised = tx.reviseFact(fact.id(), umFato(corrente, "-49.99", DIA), A_CLASSIFICAR);

			assertThat(revised.facts()).singleElement().satisfies(e -> {
				assertThat(e.amount()).isEqualTo(valor("-49.99"));
				assertThat(e.id()).isEqualTo(fact.id());
			});
			assertThat(revised.counters()).singleElement().satisfies(counter -> {
				assertThat(counter.account().id()).isEqualTo(mercado.id());
				assertThat(counter.amount()).isEqualTo(valor("49.99"));
			});
			assertThat(revised.title()).isEqualTo("Padaria");
			assertThat(revised.source()).isEqualTo(ClassificationSource.MANUAL);
		}

		@Test
		void pendingBecomesPosted() {
			Transaction tx = umaPendente(umFato(corrente, "-49.90", DIA, EntryStatus.PENDING))
				.classify(mercado, ClassificationSource.MANUAL);
			long factId = tx.facts().getFirst().id();

			Transaction revised = tx.reviseFact(factId,
					umFato(corrente, "-49.90", DIA.plusDays(2), EntryStatus.POSTED), A_CLASSIFICAR);

			assertThat(revised.facts().getFirst().status()).isEqualTo(EntryStatus.POSTED);
			assertThat(revised.facts().getFirst().postedOn()).isEqualTo(DIA.plusDays(2));
			assertThat(revised.counters().getFirst().status()).isEqualTo(EntryStatus.POSTED);
		}

		@Test
		void removedFactTakesTheCounterAlong() {
			Transaction tx = umGasto(corrente, "10.00", mercado);
			long factId = tx.facts().getFirst().id();

			Transaction revised = tx.reviseFact(factId, umFato(corrente, "-10.00", DIA, EntryStatus.REMOVED),
					A_CLASSIFICAR);

			assertThat(revised.entries()).extracting(Entry::status).containsOnly(EntryStatus.REMOVED);
		}

		@Test
		void withoutCountersTheDifferenceGoesToSuspense() {
			Transaction transfer = umaPendente(corrente, "-500.00").join(umaPendente(poupanca, "500.00"),
					ClassificationSource.MANUAL);
			Entry in = transfer.facts().get(1);

			Transaction revised = transfer.reviseFact(in.id(), umFato(poupanca, "480.00", DIA), A_CLASSIFICAR);

			assertThat(revised.isPending()).isTrue();
			assertThat(revised.counters()).singleElement().satisfies(counter -> {
				assertThat(counter.account().isSystem(SystemAccount.SUSPENSE)).isTrue();
				assertThat(counter.amount()).isEqualTo(valor("20.00"));
			});
		}

		@Test
		void withSeveralCountersTheDifferenceGoesToSuspenseAndComesBack() {
			Transaction split = umaPendente(corrente, "-100.00").split(
					List.of(new Allocation(mercado, valor("60.00")), new Allocation(limpeza, valor("40.00"))),
					ClassificationSource.MANUAL);
			long factId = split.facts().getFirst().id();

			Transaction more = split.reviseFact(factId, umFato(corrente, "-110.00", DIA), A_CLASSIFICAR);
			Transaction less = more.reviseFact(factId, umFato(corrente, "-105.00", DIA), A_CLASSIFICAR);
			Transaction back = less.reviseFact(factId, umFato(corrente, "-100.00", DIA), A_CLASSIFICAR);

			assertThat(more.counters()).extracting(Entry::amount)
				.containsExactly(valor("60.00"), valor("40.00"), valor("10.00"));
			assertThat(less.counters()).extracting(Entry::amount)
				.containsExactly(valor("60.00"), valor("40.00"), valor("5.00"));
			assertThat(back.counters()).extracting(Entry::amount).containsExactly(valor("60.00"), valor("40.00"));
			assertThat(back.isPending()).isFalse();
		}

		@Test
		void suspenseThatLeavesAndComesBackOnlyDiffersInTheCounterId() {
			Transaction split = umaPendente(corrente, "-100.00").split(
					List.of(new Allocation(mercado, valor("60.00")), new Allocation(limpeza, valor("40.00"))),
					ClassificationSource.MANUAL);
			long factId = split.facts().getFirst().id();
			Transaction more = split.reviseFact(factId, umFato(corrente, "-110.00", DIA), A_CLASSIFICAR);
			// como o Livro o devolve: a contrapartida criada pela revisão já tem id
			AtomicLong counterIds = new AtomicLong(700);
			Transaction stored = new Transaction(more.id(), more.date(),
					more.entries()
						.stream()
						.map(e -> e.isCounter() && e.id() == null ? e.withId(counterIds.incrementAndGet()) : e)
						.toList(),
					more.title(), more.note(), more.extraordinary(), more.source());

			Transaction recreated = stored.reviseFact(factId, umFato(corrente, "-100.00", DIA), A_CLASSIFICAR)
				.reviseFact(factId, umFato(corrente, "-110.00", DIA), A_CLASSIFICAR);

			assertThat(recreated).isNotEqualTo(stored);
			assertThat(recreated.equalsIgnoringCounterIds(stored)).isTrue();
			// a ordem das contrapartidas não conta (a recriada vai para o fim)
			List<Entry> reversed = new java.util.ArrayList<>(stored.entries());
			java.util.Collections.reverse(reversed);
			assertThat(new Transaction(stored.id(), stored.date(), reversed, stored.title(), stored.note(),
					stored.extraordinary(), stored.source()).equalsIgnoringCounterIds(recreated)).isTrue();
			// o que é decisão continua contando
			assertThat(recreated.withTitle("Outro").equalsIgnoringCounterIds(stored)).isFalse();
			assertThat(split.equalsIgnoringCounterIds(stored)).isFalse();
		}

		@Test
		void everyFieldAndEveryCounterCountsInTheComparison() {
			Transaction base = umaPendente(corrente, "-50.00").classify(mercado, ClassificationSource.MANUAL);
			Transaction same = new Transaction(base.id(), base.date(), base.entries(), base.title(), base.note(),
					base.extraordinary(), base.source());

			assertThat(base.equalsIgnoringCounterIds(same)).isTrue();
			assertThat(base.equalsIgnoringCounterIds(null)).isFalse();
			assertThat(base.equalsIgnoringCounterIds(base.withNote("outra"))).isFalse();
			assertThat(base.equalsIgnoringCounterIds(base.withExtraordinary(true))).isFalse();
			assertThat(base.equalsIgnoringCounterIds(base.withId(base.id() + 1))).isFalse();
			assertThat(base.equalsIgnoringCounterIds(new Transaction(base.id(), base.date().plusDays(1),
					base.entries(), base.title(), base.note(), base.extraordinary(), base.source()))).isFalse();
			assertThat(base.equalsIgnoringCounterIds(new Transaction(base.id(), base.date(), base.entries(),
					base.title(), base.note(), base.extraordinary(), ClassificationSource.RULE))).isFalse();
			// a mesma contrapartida em outra categoria
			Transaction other = umaPendente(corrente, "-50.00").classify(umaCategoria("Lazer"),
					ClassificationSource.MANUAL);
			Transaction sameFactOtherCounter = new Transaction(base.id(), base.date(),
					List.of(base.facts().getFirst(), other.counters().getFirst()), base.title(), base.note(),
					base.extraordinary(), base.source());
			assertThat(base.equalsIgnoringCounterIds(sameFactOtherCounter)).isFalse();
		}

		@Test
		void singleCounterThatReachesZeroLeaves() {
			Entry purchase = umFato(corrente, "-50.00", DIA);
			Entry refund = umFato(corrente, "20.00", DIA.plusDays(2));
			Transaction partial = new Transaction(1L, DIA,
					List.of(purchase, refund, Entry.counter(mercado.ref(), valor("30.00"), DIA, EntryStatus.POSTED)),
					null, null, false, ClassificationSource.MANUAL);

			Transaction revised = partial.reviseFact(refund.id(), umFato(corrente, "50.00", DIA.plusDays(2)),
					A_CLASSIFICAR);

			assertThat(revised.counters()).isEmpty();
			assertThat(revised.facts()).extracting(Entry::amount).containsExactly(valor("-50.00"), valor("50.00"));
		}

		@Test
		void refusesAnUnknownEntry() {
			Transaction tx = umaPendente(corrente, "-10.00");
			assertThatThrownBy(() -> tx.reviseFact(999_999L, umFato(corrente, "-11.00", DIA), A_CLASSIFICAR))
				.isInstanceOf(IllegalArgumentException.class);
		}

		@Test
		void refusesAFactOfAnotherAccount() {
			Transaction tx = umaPendente(corrente, "-10.00");
			long factId = tx.facts().getFirst().id();
			assertThatThrownBy(() -> tx.reviseFact(factId, umFato(poupanca, "-11.00", DIA), A_CLASSIFICAR))
				.isInstanceOf(IllegalArgumentException.class);
		}

		@Test
		void refusesWithoutTheSuspenseAccount() {
			Transaction tx = umaPendente(corrente, "-10.00");
			long factId = tx.facts().getFirst().id();
			assertThatThrownBy(() -> tx.reviseFact(factId, umFato(corrente, "-11.00", DIA), Contas.saldoInicial()))
				.isInstanceOf(IllegalArgumentException.class);
		}
	}

	@Nested
	class WithFactsAsIn {

		@Test
		void takesTheRevisedFactsAndKeepsTheDecisions() {
			Transaction pending = umaPendente(umFato(corrente, "-49.90", DIA, EntryStatus.PENDING)).withNote("pão");
			Entry fact = pending.facts().getFirst();
			Entry now = umFato(corrente, "-52.00", DIA.plusDays(1), EntryStatus.POSTED).withId(fact.id());

			Transaction rebased = pending.withFactsAsIn(id -> id.equals(fact.id()) ? Optional.of(now) : Optional.empty(),
					A_CLASSIFICAR);

			assertThat(rebased).isEqualTo(pending.reviseFact(fact.id(), now, A_CLASSIFICAR));
			assertThat(rebased.facts()).containsExactly(now);
			assertThat(rebased.isPending()).isTrue();
			assertThat(rebased.note()).isEqualTo("pão");
		}

		@Test
		void goingBackToTheOldFactsUndoesTheRevision() {
			Transaction split = umaPendente(corrente, "-100.00").split(
					List.of(new Allocation(mercado, valor("60.00")), new Allocation(limpeza, valor("40.00"))),
					ClassificationSource.MANUAL);
			Entry fact = split.facts().getFirst();
			Transaction revised = split.reviseFact(fact.id(), umFato(corrente, "-110.00", DIA), A_CLASSIFICAR);

			Transaction back = revised.withFactsAsIn(id -> Optional.of(fact), A_CLASSIFICAR);

			assertThat(back).isEqualTo(split);
		}

		@Test
		void aFactThatIsNotThereOrDidNotChangeStays() {
			Transaction transfer = umaPendente(corrente, "-500.00").join(umaPendente(poupanca, "500.00"),
					ClassificationSource.MANUAL);
			Entry out = transfer.facts().getFirst();

			Transaction same = transfer.withFactsAsIn(id -> id.equals(out.id()) ? Optional.of(out) : Optional.empty(),
					A_CLASSIFICAR);

			assertThat(same).isSameAs(transfer);
		}
	}
}
