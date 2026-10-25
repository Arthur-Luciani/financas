package dev.financas.classification.domain;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.concurrent.atomic.AtomicLong;

import dev.financas.ledger.domain.Transacoes;
import dev.financas.ledger.domain.account.Account;
import dev.financas.ledger.domain.transaction.Channel;
import dev.financas.ledger.domain.transaction.Entry;
import dev.financas.ledger.domain.transaction.EntryStatus;
import dev.financas.ledger.domain.transaction.PersonType;
import dev.financas.ledger.domain.transaction.ReportedCounterparty;
import dev.financas.ledger.domain.transaction.Transaction;

/**
 * Lançamentos de fato com contraparte, como a fonte entrega, para os testes da Classificação. Os
 * fatos e as transações já saem com id, como se viessem do banco. Valores no sinal do livro
 * ({@code "-55.00"} é saída).
 */
public final class Fatos {

	private static final AtomicLong IDS = new AtomicLong(80_000);

	public static final LocalDate DIA = LocalDate.of(2026, 8, 5);

	private Fatos() {
	}

	public static ReportedCounterparty nome(String nome) {
		return new ReportedCounterparty(nome, null, null, null);
	}

	public static ReportedCounterparty empresa(String nome) {
		return new ReportedCounterparty(nome, null, PersonType.COMPANY, null);
	}

	public static ReportedCounterparty pessoa(String nome) {
		return new ReportedCounterparty(nome, null, PersonType.INDIVIDUAL, null);
	}

	public static ReportedCounterparty documento(String nome, String documento) {
		return new ReportedCounterparty(nome, documento, null, null);
	}

	public static Entry fato(Account conta, String valor, LocalDate dia, Channel meio, String descricao,
			ReportedCounterparty contraparte) {
		return Entry.fact(conta, new BigDecimal(valor), dia, EntryStatus.POSTED, meio, descricao, contraparte)
			.withId(IDS.incrementAndGet());
	}

	/** Pix pendente de classificação, para a empresa {@code nome}, no dia. */
	public static Transaction pix(Account conta, String valor, String nome, LocalDate dia) {
		return pendente(fato(conta, valor, dia, Channel.PIX, valor.startsWith("-") ? "PIX ENVIADO" : "PIX RECEBIDO",
				empresa(nome)));
	}

	public static Transaction pix(Account conta, String valor, String nome) {
		return pix(conta, valor, nome, DIA);
	}

	public static Transaction pendente(Entry fato) {
		return Transacoes.umaPendente(fato);
	}
}
