package dev.financas.sources.domain;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Set;
import java.util.concurrent.atomic.AtomicLong;

import dev.financas.ledger.domain.account.Account;
import dev.financas.ledger.domain.transaction.Channel;
import dev.financas.ledger.domain.transaction.Entry;
import dev.financas.ledger.domain.transaction.EntryStatus;
import dev.financas.ledger.domain.transaction.ReportedCounterparty;
import dev.financas.sources.domain.reconciliation.LinkedFact;
import dev.financas.sources.domain.snapshot.SourceTransaction;

/**
 * O que a fonte entrega e o que o Livro já tem, para os testes das Fontes. Valores no sinal do
 * livro ({@code "-55.00"} é saída). Os lançamentos já saem com id, como se viessem do banco.
 */
public final class Registros {

	private static final AtomicLong IDS = new AtomicLong(90_000);

	public static final String CONTA = "conta-1";

	public static final LocalDate DIA = LocalDate.of(2026, 8, 5);

	private Registros() {
	}

	/** Uma transação efetivada da fonte, sem {@code providerId} nem contraparte. */
	public static SourceTransaction umaDaFonte(String id, String valor, LocalDate dia) {
		return new SourceTransaction(id, null, CONTA, new BigDecimal(valor), dia, EntryStatus.POSTED, Channel.PIX,
				"PIX " + valor, null, null);
	}

	public static SourceTransaction pendente(SourceTransaction tx) {
		return comStatus(tx, EntryStatus.PENDING);
	}

	public static SourceTransaction comStatus(SourceTransaction tx, EntryStatus status) {
		return new SourceTransaction(tx.externalId(), tx.providerId(), tx.accountExternalId(), tx.amount(), tx.date(),
				status, tx.channel(), tx.description(), tx.counterparty(), tx.suggestedNote());
	}

	public static SourceTransaction comProviderId(SourceTransaction tx, String providerId) {
		return new SourceTransaction(tx.externalId(), providerId, tx.accountExternalId(), tx.amount(), tx.date(),
				tx.status(), tx.channel(), tx.description(), tx.counterparty(), tx.suggestedNote());
	}

	public static SourceTransaction comContraparte(SourceTransaction tx, ReportedCounterparty counterparty) {
		return new SourceTransaction(tx.externalId(), tx.providerId(), tx.accountExternalId(), tx.amount(), tx.date(),
				tx.status(), tx.channel(), tx.description(), counterparty, tx.suggestedNote());
	}

	/** A mesma transação com outro id da fonte, valor e data (o efetivado que chega com id novo). */
	public static SourceTransaction comoOutra(SourceTransaction tx, String id, String valor, LocalDate dia) {
		return new SourceTransaction(id, tx.providerId(), tx.accountExternalId(), new BigDecimal(valor), dia,
				tx.status(), tx.channel(), tx.description(), tx.counterparty(), tx.suggestedNote());
	}

	public static SourceTransaction comDescricao(SourceTransaction tx, String descricao) {
		return new SourceTransaction(tx.externalId(), tx.providerId(), tx.accountExternalId(), tx.amount(), tx.date(),
				tx.status(), tx.channel(), descricao, tx.counterparty(), tx.suggestedNote());
	}

	/** O lançamento de fato que o Livro gravou para {@code tx}, vinculado a ela. */
	public static LinkedFact noLivro(Account conta, SourceTransaction tx) {
		return noLivro(conta, tx, false);
	}

	public static LinkedFact noLivro(Account conta, SourceTransaction tx, boolean juntada) {
		Entry fato = Entry.fact(conta, tx.amount(), tx.date(), tx.status(), tx.channel(), tx.description(),
				tx.counterparty());
		return new LinkedFact(fato.withId(IDS.incrementAndGet()), Set.of(tx.externalId()),
				tx.providerId() == null ? Set.of() : Set.of(tx.providerId()), juntada);
	}

	/** O mesmo vínculo com o lançamento num status (o removido pela fonte). */
	public static LinkedFact comStatus(LinkedFact vinculo, EntryStatus status) {
		Entry fato = vinculo.entry();
		return new LinkedFact(new Entry(fato.id(), fato.account(), fato.amount(), fato.postedOn(), status, fato.role(),
				fato.channel(), fato.description(), fato.counterparty()), vinculo.externalIds(), vinculo.providerIds(),
				vinculo.joined());
	}
}
