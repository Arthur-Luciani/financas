package dev.financas.ledger.application.account;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.annotation.Primary;
import org.springframework.stereotype.Component;

import dev.financas.history.application.ChangeRecorder;
import dev.financas.history.domain.AggregateKey;
import dev.financas.ledger.application.LedgerAggregates;
import dev.financas.ledger.domain.account.Account;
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
		Account before = account.id() == null ? null : delegate.findById(account.id()).orElse(null);
		Account saved = delegate.save(account);
		recorder.changed(key(saved.id()), before, saved);
		return saved;
	}

	@Override
	public void delete(long id) {
		Account before = delegate.findById(id).orElse(null);
		delegate.delete(id);
		recorder.changed(key(id), before, null);
	}

	@Override
	public List<Account> findAll() {
		return delegate.findAll();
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
	public List<Account> findSystemAccounts() {
		return delegate.findSystemAccounts();
	}

	@Override
	public List<Account> findBatch(long afterId, int limit) {
		return delegate.findBatch(afterId, limit);
	}

	@Override
	public List<Account> findByIds(Collection<Long> ids) {
		return delegate.findByIds(ids);
	}

	private static AggregateKey key(long id) {
		return new AggregateKey(LedgerAggregates.ACCOUNT, id);
	}
}
