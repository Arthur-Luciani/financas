package dev.financas.ledger.infra.account;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import org.springframework.stereotype.Component;

import tools.jackson.databind.json.JsonMapper;

import dev.financas.history.application.TrackedAggregate;
import dev.financas.ledger.application.LedgerAggregates;
import dev.financas.ledger.domain.account.Account;
import dev.financas.ledger.domain.account.AccountClass;
import dev.financas.ledger.domain.account.AccountType;
import dev.financas.ledger.domain.account.BankDetails;
import dev.financas.ledger.domain.account.ChartOfAccounts;
import dev.financas.ledger.domain.account.SystemAccount;
import dev.financas.ledger.infra.balance.JdbcBalanceAssertionRepository;
import dev.financas.ledger.infra.transaction.JdbcTransactionRepository;

/**
 * A conta no histórico. O desfazer passa pelas regras do plano de contas: o nome que volta não pode
 * ter sido tomado por outra conta que fica (a criada na mesma alteração, que sai junto, não conta), e a
 * conta criada só sai se não tem lançamentos, âncoras nem subcontas.
 */
@Component
public class TrackedAccounts implements TrackedAggregate<Account> {

	private final JdbcAccountRepository accounts;

	private final JdbcTransactionRepository transactions;

	private final JdbcBalanceAssertionRepository anchors;

	private final JsonMapper json;

	public TrackedAccounts(JdbcAccountRepository accounts, JdbcTransactionRepository transactions,
			JdbcBalanceAssertionRepository anchors, JsonMapper json) {
		this.accounts = accounts;
		this.transactions = transactions;
		this.anchors = anchors;
		this.json = json;
	}

	@Override
	public String type() {
		return LedgerAggregates.ACCOUNT;
	}

	@Override
	public Map<Long, Account> findByIds(Collection<Long> ids) {
		Map<Long, Account> found = new HashMap<>();
		accounts.findByIds(ids).forEach(account -> found.put(account.id(), account));
		return found;
	}

	/**
	 * Os nomes conferidos contra os candidatos de todos os nomes que voltam, lidos de uma vez, e os apagados conferidos
	 * numa leitura por condição (#565). O plano lido segue o que já voltou: um nome que uma conta deste trecho
	 * deixou livre (ou tomou) vale para as seguintes, como se fosse relido.
	 */
	@Override
	public void restore(List<Account> states, List<Long> removedIds) {
		// quem tem hoje cada nome que volta (candidatos lidos de uma vez); o banco exige nome único a cada gravação
		Map<String, Long> holders = new HashMap<>();
		if (!states.isEmpty()) {
			List<Account> candidates = accounts.findNameCandidates(states.stream().map(Account::name).toList());
			candidates.forEach(account -> holders.put(nameKey(account.name()), account.id()));
			// As contas que saem não disputam nome (a criada na mesma alteração, por exemplo): a conferência é contra
			// o plano como ficará, com os estados aplicados e as apagadas fora (#597).
			ChartOfAccounts plan = new ChartOfAccounts(
					candidates.stream().filter(account -> !removedIds.contains(account.id())).toList());
			for (Account state : states) {
				plan = plan.with(state);
			}
			for (Account state : states) {
				plan.ensureNameAvailable(state.name(), state.id());
			}
		}
		// Quem toma o nome de uma conta que ainda o tem (a que sai, ou a que ainda vai ser renomeada) espera a vez.
		List<Account> pending = saveWhatCan(states, holders);
		if (!removedIds.isEmpty()) {
			Map<Long, Account> removed = findByIds(removedIds);
			Set<Long> withEntries = transactions.accountsWithEntries(removedIds);
			Map<Long, ?> withAnchors = anchors.findByAccounts(removedIds);
			Map<Long, Set<Long>> children = accounts.childrenOf(removedIds);
			Set<Long> deleted = new HashSet<>();
			for (long id : removedIds) {
				Account account = Optional.ofNullable(removed.get(id)).orElseThrow();
				if (withEntries.contains(id)) {
					throw new IllegalStateException(
							"\"" + account.name() + "\" já tem lançamentos e não pode ser apagada");
				}
				if (withAnchors.containsKey(id)) {
					throw new IllegalStateException(
							"\"" + account.name() + "\" já tem âncoras de saldo e não pode ser apagada");
				}
				// a filha apagada antes (a ordem do desfazer apaga as filhas antes da mãe) não conta mais
				if (!deleted.containsAll(children.getOrDefault(id, Set.of()))) {
					throw new IllegalStateException("\"" + account.name() + "\" tem subcontas e não pode ser apagada");
				}
				accounts.delete(id);
				deleted.add(id);
				holders.values().removeIf(holder -> holder == id);
			}
		}
		if (!saveWhatCan(pending, holders).isEmpty()) {
			throw new IllegalStateException("Já existe uma conta chamada \"" + pending.getFirst().name() + "\"");
		}
	}

	/** Grava, em passadas, os estados cujo nome nenhuma outra conta tem hoje; devolve os que ainda esperam. */
	private List<Account> saveWhatCan(List<Account> states, Map<String, Long> holders) {
		List<Account> pending = new ArrayList<>(states);
		boolean progress = true;
		while (progress && !pending.isEmpty()) {
			List<Account> waiting = new ArrayList<>();
			for (Account state : pending) {
				Long holder = holders.get(nameKey(state.name()));
				if (holder != null && !holder.equals(state.id())) {
					waiting.add(state);
					continue;
				}
				Account saved = accounts.save(state);
				holders.values().removeIf(id -> id.equals(saved.id()));
				holders.put(nameKey(saved.name()), saved.id());
			}
			progress = waiting.size() < pending.size();
			pending = waiting;
		}
		return pending;
	}

	private static String nameKey(String name) {
		return Account.normalizeName(name).toLowerCase(Locale.ROOT);
	}

	@Override
	public String toSnapshot(Account state) {
		return json.writeValueAsString(AccountSnapshot.of(state));
	}

	@Override
	public Account fromSnapshot(String snapshot) {
		return json.readValue(snapshot, AccountSnapshot.class).toDomain();
	}

	/** A conta como fica no histórico. */
	record AccountSnapshot(Long id, String name, AccountClass klass, AccountType type, Long parentId, int position,
			boolean archived, SystemAccount system, LocalDate openedOn, LocalDate closedOn, String institution,
			String identification, boolean bankDetails) {

		static AccountSnapshot of(Account a) {
			BankDetails bank = a.details() instanceof BankDetails details ? details : null;
			return new AccountSnapshot(a.id(), a.name(), a.klass(), a.type(), a.parentId(), a.position(), a.archived(),
					a.system(), a.openedOn(), a.closedOn(), bank == null ? null : bank.institution(),
					bank == null ? null : bank.identification(), bank != null);
		}

		Account toDomain() {
			return new Account(id, name, klass, type, parentId, position, archived, system, openedOn, closedOn,
					bankDetails ? new BankDetails(institution, identification) : null);
		}
	}
}
