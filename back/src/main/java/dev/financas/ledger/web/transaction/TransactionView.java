package dev.financas.ledger.web.transaction;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import dev.financas.ledger.domain.account.AccountClass;
import dev.financas.ledger.domain.account.AccountType;
import dev.financas.ledger.domain.account.SystemAccount;
import dev.financas.ledger.domain.transaction.Channel;
import dev.financas.ledger.domain.transaction.ClassificationSource;
import dev.financas.ledger.domain.transaction.CounterpartyAccount;
import dev.financas.ledger.domain.transaction.Entry;
import dev.financas.ledger.domain.transaction.EntryRole;
import dev.financas.ledger.domain.transaction.EntryStatus;
import dev.financas.ledger.domain.transaction.Nature;
import dev.financas.ledger.domain.transaction.PersonType;
import dev.financas.ledger.domain.transaction.ReportedCounterparty;
import dev.financas.ledger.domain.transaction.Transaction;
import org.jspecify.annotations.Nullable;

/**
 * Uma transação na API. Valores no sinal do livro; a conta de cada lançamento vem com a classe, o
 * tipo e o código de sistema (o nome está na lista de contas, inclusive as arquivadas).
 *
 * @param pending tem lançamento em "A classificar"
 * @param natures as partes da transação e a natureza de cada uma, derivadas das contas
 */
public record TransactionView(long id, LocalDate date, @Nullable String title, @Nullable String note, boolean extraordinary,
		@Nullable ClassificationSource source, boolean pending, List<NatureView> natures, List<EntryView> entries) {

	public static TransactionView of(Transaction tx) {
		return new TransactionView(tx.id(), tx.date(), tx.title(), tx.note(), tx.extraordinary(), tx.source(),
				tx.isPending(), tx.natures().stream().map(p -> new NatureView(p.nature(), p.amount())).toList(),
				tx.entries().stream().map(EntryView::of).toList());
	}

	/**
	 * A natureza de uma transação e o valor dela.
	 *
	 * @param amount sempre positivo
	 */
	public record NatureView(Nature nature, BigDecimal amount) {
	}

	/** Um lançamento; meio, descrição e contraparte só no de fato. */
	public record EntryView(long id, long accountId, AccountClass accountClass, AccountType accountType,
			@Nullable SystemAccount accountSystem, BigDecimal amount, LocalDate postedOn, EntryStatus status, EntryRole role,
			@Nullable Channel channel, @Nullable String description, @Nullable CounterpartyView counterparty) {

		static EntryView of(Entry e) {
			return new EntryView(e.id(), e.account().id(), e.account().klass(), e.account().type(),
					e.account().system(), e.amount(), e.postedOn(), e.status(), e.role(), e.channel(), e.description(),
					e.counterparty() == null ? null : CounterpartyView.of(e.counterparty()));
		}
	}

	/** A contraparte como a fonte informou. */
	public record CounterpartyView(@Nullable String name, @Nullable String document, @Nullable PersonType personType, @Nullable String bank, @Nullable String branch,
			@Nullable String accountNumber) {

		static CounterpartyView of(ReportedCounterparty cp) {
			CounterpartyAccount account = cp.account();
			return new CounterpartyView(cp.name(), cp.document(), cp.personType(),
					account == null ? null : account.bank(), account == null ? null : account.branch(),
					account == null ? null : account.number());
		}
	}
}
