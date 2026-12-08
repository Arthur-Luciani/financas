package dev.financas.ledger.infra.transaction;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;

import org.springframework.stereotype.Component;

import tools.jackson.databind.json.JsonMapper;

import dev.financas.history.application.TrackedAggregate;
import dev.financas.ledger.application.LedgerAggregates;
import dev.financas.ledger.infra.account.JdbcAccountRepository;
import dev.financas.ledger.domain.account.Account;
import dev.financas.ledger.domain.account.AccountClass;
import dev.financas.ledger.domain.account.AccountRef;
import dev.financas.ledger.domain.account.AccountType;
import dev.financas.ledger.domain.account.SystemAccount;
import dev.financas.ledger.domain.balance.OpeningBalance;
import dev.financas.ledger.domain.transaction.Channel;
import dev.financas.ledger.domain.transaction.ClassificationSource;
import dev.financas.ledger.domain.transaction.CounterpartyAccount;
import dev.financas.ledger.domain.transaction.Entry;
import dev.financas.ledger.domain.transaction.EntryRole;
import dev.financas.ledger.domain.transaction.EntryStatus;
import dev.financas.ledger.domain.transaction.PersonType;
import dev.financas.ledger.domain.transaction.ReportedCounterparty;
import dev.financas.ledger.domain.transaction.Transaction;

/**
 * A transação no histórico: a fotografia completa (decisões e lançamentos, com os ids) e o
 * desfazer, que grava pelo repositório de verdade (o desfazer anota as mudanças ele mesmo). Uma
 * conta da fotografia pode ter deixado de existir (o desfazer da criação dela): aí o estado não
 * volta, com o motivo.
 */
@Component
public class TrackedTransactions implements TrackedAggregate<Transaction> {

	private final JdbcTransactionRepository transactions;

	private final JdbcAccountRepository accounts;

	private final JsonMapper json;

	public TrackedTransactions(JdbcTransactionRepository transactions, JdbcAccountRepository accounts,
			JsonMapper json) {
		this.transactions = transactions;
		this.accounts = accounts;
		this.json = json;
	}

	@Override
	public String type() {
		return LedgerAggregates.TRANSACTION;
	}

	@Override
	public Map<Long, Transaction> findByIds(Collection<Long> ids) {
		Map<Long, Transaction> found = new HashMap<>();
		transactions.findByIds(ids).forEach(tx -> found.put(tx.id(), tx));
		return found;
	}

	@Override
	public void restore(List<Transaction> states, List<Long> removedIds) {
		Set<Long> accountIds = new LinkedHashSet<>();
		states.forEach(tx -> tx.entries().forEach(entry -> accountIds.add(entry.account().id())));
		Set<Long> existing = new HashSet<>();
		accounts.findByIds(accountIds).forEach(account -> existing.add(account.id()));
		accountIds.stream()
			.filter(id -> !existing.contains(id))
			.findFirst()
			.ifPresent(id -> {
				throw new IllegalStateException("A conta " + id + " não existe mais: refaça antes a alteração que a criou");
			});
		transactions.saveAll(states, removedIds);
		// a marca é uma por conta: se a conta já tem outra abertura (criada depois da que volta), a que
		// volta fica sem ela, e o recálculo no fim da alteração fica com uma só
		states.stream().filter(OpeningBalance::isOpening).forEach(opening -> {
			long accountId = opening.facts().getFirst().account().id();
			if (transactions.findOpeningBalances(accountId).isEmpty()) {
				transactions.markOpeningBalance(opening.id(), accountId);
			}
		});
	}

	/**
	 * Os fatos como estão em {@code reference} ou, se ela não os tem (o desfazer de juntar ou separar
	 * os leva de uma transação a outra), como estão agora no Livro.
	 */
	@Override
	public Transaction withFactsOf(Transaction state, Transaction reference) {
		return withFactsOf(List.of(state), Collections.singletonList(reference)).getFirst();
	}

	/**
	 * Os fatos de cada estado como estão na referência dele ou, se ela não os tem, como estão agora no Livro: os que
	 * faltam a todas as referências numa leitura só, e a conta "A classificar" só se algum fato mudou (#565).
	 */
	@Override
	public List<Transaction> withFactsOf(List<Transaction> states, List<Transaction> references) {
		List<Map<Long, Entry>> factsOf = new ArrayList<>();
		Set<Long> missing = new LinkedHashSet<>();
		for (int i = 0; i < states.size(); i++) {
			Map<Long, Entry> facts = new HashMap<>();
			Transaction reference = references.get(i);
			if (reference != null) {
				reference.facts().forEach(fact -> facts.put(fact.id(), fact));
			}
			states.get(i)
				.facts()
				.stream()
				.map(Entry::id)
				.filter(id -> id != null && !facts.containsKey(id))
				.forEach(missing::add);
			factsOf.add(facts);
		}
		Map<Long, Entry> inLedger = new HashMap<>();
		if (!missing.isEmpty()) {
			transactions.findByEntryIds(missing)
				.forEach(tx -> tx.facts()
					.stream()
					.filter(fact -> missing.contains(fact.id()))
					.forEach(fact -> inLedger.put(fact.id(), fact)));
		}
		Function<Long, Optional<Entry>> now = id -> Optional.ofNullable(inLedger.get(id));
		Account[] suspense = new Account[1];
		List<Transaction> result = new ArrayList<>(states.size());
		for (int i = 0; i < states.size(); i++) {
			Transaction state = states.get(i);
			Map<Long, Entry> facts = factsOf.get(i);
			Function<Long, Optional<Entry>> current = id -> Optional.ofNullable(facts.get(id)).or(() -> now.apply(id));
			boolean revised = state.facts()
				.stream()
				.filter(fact -> fact.id() != null)
				.anyMatch(fact -> current.apply(fact.id()).filter(other -> !other.equals(fact)).isPresent());
			if (revised && suspense[0] == null) {
				suspense[0] = accounts.findSystem(SystemAccount.SUSPENSE);
			}
			result.add(revised ? state.withFactsAsIn(current, suspense[0]) : state);
		}
		return result;
	}

	@Override
	public boolean sameState(Transaction a, Transaction b) {
		return (a == null || b == null) ? (a == null && b == null) : a.equalsIgnoringCounterIds(b);
	}

	@Override
	public String toSnapshot(Transaction state) {
		return json.writeValueAsString(TransactionSnapshot.of(state));
	}

	@Override
	public Transaction fromSnapshot(String snapshot) {
		return json.readValue(snapshot, TransactionSnapshot.class).toDomain();
	}

	/** A transação como fica no histórico. */
	record TransactionSnapshot(Long id, LocalDate date, String title, String note, boolean extraordinary,
			ClassificationSource source, List<EntrySnapshot> entries) {

		static TransactionSnapshot of(Transaction tx) {
			return new TransactionSnapshot(tx.id(), tx.date(), tx.title(), tx.note(), tx.extraordinary(), tx.source(),
					tx.entries().stream().map(EntrySnapshot::of).toList());
		}

		Transaction toDomain() {
			return new Transaction(id, date, entries.stream().map(EntrySnapshot::toDomain).toList(), title, note,
					extraordinary, source);
		}
	}

	/** Um lançamento como fica no histórico, com a conta como o lançamento a guarda. */
	record EntrySnapshot(Long id, long accountId, AccountClass accountClass, AccountType accountType,
			SystemAccount accountSystem, BigDecimal amount, LocalDate postedOn, EntryStatus status, EntryRole role,
			Channel channel, String description, CounterpartySnapshot counterparty) {

		static EntrySnapshot of(Entry e) {
			return new EntrySnapshot(e.id(), e.account().id(), e.account().klass(), e.account().type(),
					e.account().system(), e.amount(), e.postedOn(), e.status(), e.role(), e.channel(), e.description(),
					e.counterparty() == null ? null : CounterpartySnapshot.of(e.counterparty()));
		}

		Entry toDomain() {
			return new Entry(id, new AccountRef(accountId, accountClass, accountType, accountSystem), amount, postedOn,
					status, role, channel, description, counterparty == null ? null : counterparty.toDomain());
		}
	}

	/** A contraparte informada como fica no histórico. */
	record CounterpartySnapshot(String name, String document, PersonType personType, String bank, String branch,
			String number) {

		static CounterpartySnapshot of(ReportedCounterparty cp) {
			CounterpartyAccount account = cp.account();
			return new CounterpartySnapshot(cp.name(), cp.document(), cp.personType(),
					account == null ? null : account.bank(), account == null ? null : account.branch(),
					account == null ? null : account.number());
		}

		ReportedCounterparty toDomain() {
			CounterpartyAccount account = bank == null && branch == null && number == null ? null
					: new CounterpartyAccount(bank, branch, number);
			return new ReportedCounterparty(name, document, personType, account);
		}
	}
}
