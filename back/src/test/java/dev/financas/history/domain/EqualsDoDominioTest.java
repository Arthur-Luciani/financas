package dev.financas.history.domain;

import static dev.financas.ledger.domain.Contas.umaCategoria;
import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.Test;

import dev.financas.classification.domain.classifier.Classifier;
import dev.financas.classification.domain.guess.CategoryGuesses;
import dev.financas.classification.domain.payee.Payee;
import dev.financas.classification.domain.payee.PayeeIdentifier;
import dev.financas.classification.domain.payee.Payees;
import dev.financas.insights.domain.coverage.MonthCoverage;
import dev.financas.ledger.domain.account.ChartOfAccounts;
import dev.financas.ledger.domain.balance.DateRange;

/** ADR-0045: o valor do domínio compara por conteúdo (o histórico compara o antes e o depois por equals). */
class EqualsDoDominioTest {

	private static final LocalDate HOJE = LocalDate.of(2026, 11, 5);

	private static void iguaisSoPeloConteudo(Object a, Object mesmoConteudo, Object diferente) {
		assertThat(a).isEqualTo(mesmoConteudo).hasSameHashCodeAs(mesmoConteudo).isNotEqualTo(diferente);
	}

	private static Payees payees(String nome) {
		return new Payees(List.of(new Payee(1L, Set.of(PayeeIdentifier.name(nome)), null)));
	}

	@Test
	void chartOfAccounts() {
		var mercado = umaCategoria("Mercado");
		iguaisSoPeloConteudo(new ChartOfAccounts(List.of(mercado)), new ChartOfAccounts(List.of(mercado)),
				new ChartOfAccounts(List.of(umaCategoria("Lazer"))));
	}

	@Test
	void payees() {
		iguaisSoPeloConteudo(payees("Primor"), payees("Primor"), payees("Outro"));
	}

	@Test
	void classifier() {
		iguaisSoPeloConteudo(Classifier.of(payees("Primor"), List.of(), List.of()),
				Classifier.of(payees("Primor"), List.of(), List.of()), Classifier.of(payees("Outro"), List.of(), List.of()));
	}

	@Test
	void categoryGuesses() {
		iguaisSoPeloConteudo(CategoryGuesses.of(Classifier.of(payees("Primor"), List.of(), List.of()), List.<CategoryGuesses.Tally>of()),
				CategoryGuesses.of(Classifier.of(payees("Primor"), List.of(), List.of()), List.<CategoryGuesses.Tally>of()),
				CategoryGuesses.of(Classifier.of(payees("Outro"), List.of(), List.of()), List.<CategoryGuesses.Tally>of()));
	}

	@Test
	void monthCoverage() {
		List<DateRange> janeiro = List.of(new DateRange(LocalDate.of(2026, 1, 1), LocalDate.of(2026, 1, 31)));
		List<DateRange> fevereiro = List.of(new DateRange(LocalDate.of(2026, 2, 1), LocalDate.of(2026, 2, 28)));
		iguaisSoPeloConteudo(MonthCoverage.of(List.of(janeiro), HOJE), MonthCoverage.of(List.of(janeiro), HOJE),
				MonthCoverage.of(List.of(fevereiro), HOJE));
	}

}
