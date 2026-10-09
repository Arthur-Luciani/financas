package dev.financas.ledger.infra.account;

import java.time.LocalDate;
import java.util.List;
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
 * ter sido tomado por outra conta, e a conta criada só sai se não tem lançamentos, âncoras nem
 * subcontas.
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
		for (Account state : states) {
			new ChartOfAccounts(accounts.findAll()).ensureNameAvailable(state.name(), state.id());
			accounts.save(state);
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
			if (accounts.findAll().stream().anyMatch(other -> Objects.equals(other.parentId(), id))) {
				throw new IllegalStateException("\"" + account.name() + "\" tem subcontas e não pode ser apagada");
			}
			accounts.delete(id);
		}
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
