package dev.financas.ledger.application.account;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.annotation.Primary;
import org.springframework.stereotype.Component;

import dev.financas.history.application.ChangeRecorder;
import dev.financas.history.domain.AggregateChange;
import dev.financas.history.domain.AggregateKey;
import dev.financas.ledger.application.LedgerAggregates;
import dev.financas.ledger.domain.account.Account;
import dev.financas.ledger.domain.account.AccountClass;
import dev.financas.ledger.domain.account.AccountType;
import dev.financas.ledger.domain.account.SystemAccount;

/**
 * O repositório de contas que os casos de uso recebem: grava pelo de verdade e anota no histórico
 * o antes e o depois de cada conta (ADR-0016), relidos do banco.
 */
@Primary
@Component
public class RecordingAccountRepository implements AccountRepository {

	private final AccountRepository delegate;

	private final ChangeRecorder recorder;

	public RecordingAccountRepository(@Qualifier("jdbcAccountRepository") AccountRepository delegate,
			ChangeRecorder recorder) {
		this.delegate = delegate;
		this.recorder = recorder;
	}

	@Override
	public Account save(Account account) {
		Account before = account.id() == null ? null : before(account.id());
		Account saved = delegate.save(account);
		recorder.changed(key(saved.id()), before, saved);
		return saved;
	}

	@Override
	public void delete(long id) {
		Account before = before(id);
		delegate.delete(id);
		recorder.changed(key(id), before, null);
	}

	@Override
	public List<Account> findAll() {
		return delegate.findAll();
	}

	@Override
	public List<Account> findPage(AccountFilter filter, int offset, int limit) {
		return delegate.findPage(filter, offset, limit);
	}

	@Override
	public List<Account> findWithParents(java.util.Collection<Long> ids) {
		return delegate.findWithParents(ids);
	}

	@Override
	public java.util.Map<Long, Integer> countActiveChildren(java.util.Collection<Long> parentIds) {
		return delegate.countActiveChildren(parentIds);
	}

	@Override
	public List<TreeRow> findActiveTree(AccountClass klass, int offset, int limit) {
		return delegate.findActiveTree(klass, offset, limit);
	}

	@Override
	public int countActiveTree(AccountClass klass) {
		return delegate.countActiveTree(klass);
	}

	@Override
	public List<Account> findArchivedCategories(AccountClass klass, int offset, int limit) {
		return delegate.findArchivedCategories(klass, offset, limit);
	}

	@Override
	public int countArchivedCategories(AccountClass klass) {
		return delegate.countArchivedCategories(klass);
	}

	@Override
	public List<Account> findNameCandidates(String name) {
		return delegate.findNameCandidates(name);
	}

	@Override
	public List<Account> findNameCandidates(Collection<String> names) {
		return delegate.findNameCandidates(names);
	}

	@Override
	public List<Account> findChildren(long parentId) {
		return delegate.findChildren(parentId);
	}

	@Override
	public boolean hasChildren(long id) {
		return delegate.hasChildren(id);
	}

	@Override
	public List<Account> findSiblings(Long parentId, AccountClass klass) {
		return delegate.findSiblings(parentId, klass);
	}

	@Override
	public int nextPosition(Long parentId) {
		return delegate.nextPosition(parentId);
	}

	@Override
	public Optional<Account> findTopLevelOfType(AccountType type) {
		return delegate.findTopLevelOfType(type);
	}

	@Override
	public List<Account> findByTypes(Collection<AccountType> types) {
		return delegate.findByTypes(types);
	}

	@Override
	public List<Account> findChildrenOfType(AccountType type) {
		return delegate.findChildrenOfType(type);
	}

	@Override
	public Optional<Account> findById(long id) {
		return delegate.findById(id);
	}

	@Override
	public Account findSystem(SystemAccount code) {
		return delegate.findSystem(code);
	}

	@Override
	public List<Account> findSystemAccounts(Collection<SystemAccount> codes) {
		return delegate.findSystemAccounts(codes);
	}

	@Override
	public List<Account> findBatch(long afterId, int limit) {
		return delegate.findBatch(afterId, limit);
	}

	@Override
	public List<Account> findByIds(Collection<Long> ids) {
		return delegate.findByIds(ids);
	}

	/**
	 * O antes: o último depois que a alteração aberta já tem, ou, se ele ainda não mudou nela, o que está no banco (o
	 * primeiro antes sempre vem do banco, ADR-0016; #565).
	 */
	private Account before(long id) {
		Optional<AggregateChange> open = recorder.openChange(key(id));
		return open.isPresent() ? (Account) open.get().after() : delegate.findById(id).orElse(null);
	}

	private static AggregateKey key(long id) {
		return new AggregateKey(LedgerAggregates.ACCOUNT, id);
	}
}
