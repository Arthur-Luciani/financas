package dev.financas.ledger.domain;

import static dev.financas.ledger.domain.Contas.propriasNaoAcompanhadas;
import static dev.financas.ledger.domain.Contas.saldoInicial;
import static dev.financas.ledger.domain.Contas.umCartao;
import static dev.financas.ledger.domain.Contas.umaCategoria;
import static dev.financas.ledger.domain.Contas.umaCategoriaDeReceita;
import static dev.financas.ledger.domain.Contas.umaCorrente;
import static dev.financas.ledger.domain.Contas.umaSubcategoria;
import static dev.financas.ledger.domain.Transacoes.umFato;
import static dev.financas.ledger.domain.Transacoes.umaPendente;
import static dev.financas.ledger.domain.Transacoes.valor;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import java.time.LocalDate;

import org.assertj.core.groups.Tuple;
import org.junit.jupiter.api.Test;

import dev.financas.ledger.domain.account.Account;
import dev.financas.ledger.domain.transaction.ClassificationSource;
import dev.financas.ledger.domain.transaction.Entry;
import dev.financas.ledger.domain.transaction.Nature;
import dev.financas.ledger.domain.transaction.NaturePart;
import dev.financas.ledger.domain.transaction.Transaction;

/** "Os casos reais" do ADR-0014, um teste por linha da tabela. */
class RealCasesTest {

	private final Account corrente = umaCorrente();

	private static void assertEntries(Transaction tx, Object... accountAndAmount) {
		assertThat(tx.entries()).extracting(entry -> entry.account().id(), Entry::amount)
			.containsExactlyInAnyOrder(tuplesOf(accountAndAmount));
	}

	private static Tuple[] tuplesOf(Object... accountAndAmount) {
		Tuple[] tuples = new Tuple[accountAndAmount.length / 2];
		for (int i = 0; i < tuples.length; i++) {
			Account account = (Account) accountAndAmount[2 * i];
			tuples[i] = tuple(account.id(), valor((String) accountAndAmount[2 * i + 1]));
		}
		return tuples;
	}

	private static void assertNature(Transaction tx, Nature nature) {
		assertThat(tx.natures()).extracting(NaturePart::nature).containsOnly(nature);
	}

	@Test
	void debitAtTheMarket() {
		Account mercado = umaCategoria("Mercado");

		Transaction tx = umaPendente(corrente, "-87.40").classify(mercado, ClassificationSource.MANUAL);

		assertEntries(tx, corrente, "-87.40", mercado, "87.40");
		assertNature(tx, Nature.EXPENSE);
	}

	@Test
	void footballByRule() {
		Account futebol = umaSubcategoria(umaCategoria("Esporte"), "Futebol");

		Transaction tx = umaPendente(corrente, "-55.00").classify(futebol, ClassificationSource.RULE);

		assertEntries(tx, corrente, "-55.00", futebol, "55.00");
		assertThat(tx.source()).isEqualTo(ClassificationSource.RULE);
		assertNature(tx, Nature.EXPENSE);
	}

	@Test
	void salary() {
		Account receitas = umaCategoriaDeReceita("Receitas");

		Transaction tx = umaPendente(corrente, "4100.00").classify(receitas, ClassificationSource.AUTO);

		assertEntries(tx, corrente, "4100.00", receitas, "-4100.00");
		assertThat(tx.source()).isEqualTo(ClassificationSource.AUTO);
		assertNature(tx, Nature.INCOME);
	}

	@Test
	void investmentYield() {
		Account rendimentos = umaCategoriaDeReceita("Rendimentos");

		Transaction tx = umaPendente(corrente, "0.57").classify(rendimentos, ClassificationSource.AUTO);

		assertEntries(tx, corrente, "0.57", rendimentos, "-0.57");
		assertNature(tx, Nature.INCOME);
	}

	@Test
	void returnedPix() {
		Transaction sent = umaPendente(corrente, "-22.57", LocalDate.of(2026, 8, 5));
		Transaction returned = umaPendente(corrente, "22.57", LocalDate.of(2026, 8, 7));

		Transaction tx = sent.join(returned, ClassificationSource.AUTO);

		assertEntries(tx, corrente, "-22.57", corrente, "22.57");
		assertThat(tx.entries()).extracting(Entry::postedOn)
			.containsExactly(LocalDate.of(2026, 8, 5), LocalDate.of(2026, 8, 7));
		assertThat(tx.source()).isEqualTo(ClassificationSource.AUTO);
		assertNature(tx, Nature.REVERSAL);
	}

	@Test
	void pixToMyself() {
		Account own = propriasNaoAcompanhadas();

		Transaction tx = umaPendente(corrente, "-500.00").classify(own, ClassificationSource.RULE);

		assertEntries(tx, corrente, "-500.00", own, "500.00");
		assertNature(tx, Nature.TRANSFER);
	}

	@Test
	void pixReceivedWithoutRule() {
		Account receitas = umaCategoriaDeReceita("Receitas");
		Account mercado = umaCategoria("Mercado");
		Transaction tx = umaPendente(corrente, "40.00");

		assertEntries(tx, corrente, "40.00", Transacoes.A_CLASSIFICAR, "-40.00");
		assertNature(tx, Nature.PENDING);

		Transaction asIncome = tx.classify(receitas, ClassificationSource.MANUAL);
		assertEntries(asIncome, corrente, "40.00", receitas, "-40.00");
		assertNature(asIncome, Nature.INCOME);

		Transaction asRefund = tx.classify(mercado, ClassificationSource.MANUAL);
		assertEntries(asRefund, corrente, "40.00", mercado, "-40.00");
		assertNature(asRefund, Nature.REFUND);
	}

	@Test
	void extraordinaryDrumKit() {
		Account musica = umaSubcategoria(umaCategoria("Hobbies"), "Música");

		Transaction tx = umaPendente(corrente, "-9459.00").classify(musica, ClassificationSource.MANUAL)
			.withExtraordinary(true);

		assertEntries(tx, corrente, "-9459.00", musica, "9459.00");
		assertThat(tx.extraordinary()).isTrue();
		assertNature(tx, Nature.EXPENSE);
	}

	@Test
	void openingBalance() {
		Account opening = saldoInicial();

		Transaction tx = umaPendente(corrente, "1234.56").classify(opening, ClassificationSource.AUTO);

		assertEntries(tx, corrente, "1234.56", opening, "-1234.56");
		assertNature(tx, Nature.ADJUSTMENT);
	}

	@Test
	void creditCardPurchaseOnThePurchaseDate() {
		Account cartao = umCartao();
		Account restaurantes = umaCategoria("Restaurantes");
		LocalDate purchase = LocalDate.of(2026, 8, 28);
		Entry fact = umFato(cartao, "-120.00", LocalDate.of(2026, 8, 30));

		Transaction tx = Transaction.pending(purchase, fact, Transacoes.A_CLASSIFICAR)
			.classify(restaurantes, ClassificationSource.MANUAL);

		assertEntries(tx, cartao, "-120.00", restaurantes, "120.00");
		assertThat(tx.date()).isEqualTo(purchase);
		assertNature(tx, Nature.EXPENSE);
	}

	@Test
	void creditCardBillPayment() {
		Account cartao = umCartao();

		Transaction tx = umaPendente(corrente, "-300.00").join(umaPendente(cartao, "300.00"),
				ClassificationSource.MANUAL);

		assertEntries(tx, corrente, "-300.00", cartao, "300.00");
		assertNature(tx, Nature.DEBT_PAYMENT);
	}
}
