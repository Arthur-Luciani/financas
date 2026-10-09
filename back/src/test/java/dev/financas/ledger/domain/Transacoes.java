package dev.financas.ledger.domain;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.concurrent.atomic.AtomicLong;

import dev.financas.ledger.domain.account.Account;
import dev.financas.ledger.domain.transaction.Channel;
import dev.financas.ledger.domain.transaction.ClassificationSource;
import dev.financas.ledger.domain.transaction.Entry;
import dev.financas.ledger.domain.transaction.EntryStatus;
import dev.financas.ledger.domain.transaction.Transaction;

/**
 * Transações e lançamentos prontos para os testes do Livro. Valores em texto ({@code "87.40"});
 * os lançamentos de fato e as transações já saem com id, como se viessem do banco.
 */
public final class Transacoes {

	private static final AtomicLong IDS = new AtomicLong(5_000);

	/** A conta "A classificar" de todos os testes. */
	public static final Account A_CLASSIFICAR = Contas.aClassificar();

	public static final LocalDate DIA = LocalDate.of(2026, 8, 5);

	private Transacoes() {
	}

	public static BigDecimal valor(String valor) {
		return new BigDecimal(valor);
	}

	/** Lançamento de fato efetivado, com o valor no sinal do livro ({@code "-87.40"} é saída). */
	public static Entry umFato(Account conta, String valorComSinal, LocalDate data) {
		return umFato(conta, valorComSinal, data, EntryStatus.POSTED);
	}

	public static Entry umFato(Account conta, String valorComSinal, LocalDate data, EntryStatus status) {
		Entry fato = Entry.fact(conta, valor(valorComSinal), data, status, Channel.PIX, "PIX " + valorComSinal, null);
		return fato.withId(IDS.incrementAndGet());
	}

	/** Transação nova, com o fato contra "A classificar". */
	public static Transaction umaPendente(Account conta, String valorComSinal, LocalDate data) {
		return umaPendente(umFato(conta, valorComSinal, data));
	}

	public static Transaction umaPendente(Account conta, String valorComSinal) {
		return umaPendente(conta, valorComSinal, DIA);
	}

	public static Transaction umaPendente(Entry fato) {
		return Transaction.pending(fato.postedOn(), fato, A_CLASSIFICAR).withId(IDS.incrementAndGet());
	}

	/** Gasto de {@code valor} (positivo) na conta, classificado na categoria. */
	public static Transaction umGasto(Account conta, String valor, Account categoria) {
		return umaPendente(conta, valor(valor).negate().toPlainString()).classify(categoria, ClassificationSource.MANUAL);
	}

	/** Receita de {@code valor} (positivo) na conta, classificada na categoria de receita. */
	public static Transaction umaReceita(Account conta, String valor, Account categoria) {
		return umaPendente(conta, valor).classify(categoria, ClassificationSource.AUTO);
	}
}
