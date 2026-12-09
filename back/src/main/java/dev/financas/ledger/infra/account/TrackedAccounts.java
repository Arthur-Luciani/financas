package dev.financas.ledger.infra.account;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;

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
	public Optional<Account> find(long id) {
		return accounts.findById(id);
	}

	@Override
	public void restore(List<Account> states, List<Long> removedIds) {
		// As contas que saem não disputam nome: quem volta pode tomar o de uma criada na mesma alteração.
		// A conferência é contra o plano como ficará (estados aplicados, apagadas fora).
		ChartOfAccounts plan = new ChartOfAccounts(accounts.findAll());
		for (Account state : states) {
			plan = plan.with(state);
		}
		List<Account> remaining = plan.accounts().stream().filter(a -> !removedIds.contains(a.id())).toList();
		ChartOfAccounts finalPlan = new ChartOfAccounts(remaining);
		for (Account state : states) {
			finalPlan.ensureNameAvailable(state.name(), state.id());
		}
		for (long id : removedIds) {
			Account account = accounts.findById(id).orElseThrow();
			if (transactions.hasEntries(id)) {
				throw new IllegalStateException("\"" + account.name() + "\" já tem lançamentos e não pode ser apagada");
			}
			if (!anchors.findByAccount(id).isEmpty()) {
				throw new IllegalStateException(
						"\"" + account.name() + "\" já tem âncoras de saldo e não pode ser apagada");
			}
			if (remaining.stream().anyMatch(other -> Objects.equals(other.parentId(), id))) {
				throw new IllegalStateException("\"" + account.name() + "\" tem subcontas e não pode ser apagada");
			}
		}
		// O banco também exige nome único a cada gravação: quem toma o nome de outra conta que ainda o tem
		// (a que sai, ou a que ainda vai ser renomeada) espera a vez. Sem avanço, apaga as que saem.
		List<Account> pending = new ArrayList<>(states);
		boolean removed = removedIds.isEmpty();
		while (!pending.isEmpty()) {
			List<Account> waiting = new ArrayList<>();
			for (Account state : pending) {
				if (holdsName(state)) {
					waiting.add(state);
				}
				else {
					accounts.save(state);
				}
			}
			if (waiting.size() == pending.size()) {
				if (removed) {
					throw new IllegalStateException("Já existe uma conta chamada \"" + waiting.getFirst().name() + "\"");
				}
				removedIds.forEach(accounts::delete);
				removed = true;
			}
			pending = waiting;
		}
		if (!removed) {
			removedIds.forEach(accounts::delete);
		}
	}

	/** Outra conta, hoje no banco, tem o nome do estado? */
	private boolean holdsName(Account state) {
		String wanted = Account.normalizeName(state.name()).toLowerCase(Locale.ROOT);
		return accounts.findAll()
			.stream()
			.anyMatch(other -> !Objects.equals(other.id(), state.id())
					&& other.name().toLowerCase(Locale.ROOT).equals(wanted));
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
