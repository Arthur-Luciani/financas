package dev.financas.ledger.application.transaction;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.annotation.Primary;
import org.springframework.stereotype.Component;

import dev.financas.history.application.ChangeRecorder;
import dev.financas.history.application.DomainEventPublisher;
import dev.financas.history.domain.AggregateChange;
import dev.financas.history.domain.AggregateKey;
import dev.financas.ledger.application.LedgerAggregates;
import dev.financas.ledger.domain.balance.BalanceMode;
import dev.financas.ledger.domain.transaction.Transaction;

/**
 * O repositório de transações que os casos de uso recebem: grava pelo de verdade e anota no
 * histórico o antes e o depois de cada transação envolvida (ADR-0010, ADR-0016). O primeiro antes de cada
 * transação na alteração e o depois são lidos do banco, nunca tirados do objeto que o chamador passou, para o desfazer
 * comparar estados lidos do mesmo jeito: o antes numa leitura só para a gravação inteira, o depois da releitura que o
 * delegate faz ao gravar. O antes de uma transação que já mudou na alteração aberta vem dela, sem reler (#565). Depois de gravar, publica os eventos das transações que chegaram (ADR-0045); as
 * devolvidas vêm sem eles.
 */
@Primary
@Component
public class RecordingTransactionRepository implements TransactionRepository {

	private final TransactionRepository delegate;

	private final ChangeRecorder recorder;

	private final DomainEventPublisher events;

	public RecordingTransactionRepository(@Qualifier("jdbcTransactionRepository") TransactionRepository delegate,
			ChangeRecorder recorder, DomainEventPublisher events) {
		this.delegate = delegate;
		this.recorder = recorder;
		this.events = events;
	}

	@Override
	public List<Transaction> saveAll(List<Transaction> transactions, Collection<Long> deletedIds) {
		Set<Long> involved = new LinkedHashSet<>();
		transactions.stream().map(Transaction::id).filter(Objects::nonNull).forEach(involved::add);
		involved.addAll(deletedIds);
		Map<Long, Transaction> before = before(involved);
		List<Transaction> saved = delegate.saveAll(transactions, deletedIds);
		// o depois é o que o delegate releu do banco ao gravar; as apagadas ficam sem depois
		Map<Long, Transaction> after = new LinkedHashMap<>();
		saved.forEach(tx -> after.put(tx.id(), tx));
		saved.forEach(tx -> involved.add(tx.id()));
		for (long id : involved) {
			recorder.changed(key(id), before.get(id), after.get(id));
		}
		// o delegate devolve na ordem em que recebeu
		for (int i = 0; i < transactions.size(); i++) {
			events.publishAll(transactions.get(i), saved.get(i).id());
		}
		return saved;
	}

	/**
	 * O antes de cada transação envolvida: o que a alteração aberta já tem (o último depois anotado) ou, para as que
	 * ainda não mudaram nela, uma leitura só do banco (#565). O primeiro antes sempre vem do banco (ADR-0016).
	 */
	private Map<Long, Transaction> before(Set<Long> involved) {
		Map<Long, Transaction> before = new LinkedHashMap<>();
		List<Long> unknown = new ArrayList<>();
		for (long id : involved) {
			Optional<AggregateChange> open = recorder.openChange(key(id));
			if (open.isPresent()) {
				before.put(id, (Transaction) open.get().after());
			}
			else {
				unknown.add(id);
			}
		}
		if (!unknown.isEmpty()) {
			delegate.findByIds(unknown).forEach(tx -> before.put(tx.id(), tx));
		}
		return before;
	}

	@Override
	public Transaction saveOpeningBalance(long accountId, Transaction opening) {
		Transaction before = opening.id() == null ? null : before(Set.of(opening.id())).get(opening.id());
		Transaction saved = delegate.saveOpeningBalance(accountId, opening);
		recorder.changed(key(saved.id()), before, saved);
		return saved;
	}

	@Override
	public Optional<Transaction> findById(long id) {
		return delegate.findById(id);
	}

	@Override
	public List<Transaction> findByPeriod(LocalDate from, LocalDate to, Long accountId) {
		return delegate.findByPeriod(from, to, accountId);
	}

	@Override
	public List<Transaction> findByIds(Collection<Long> ids) {
		return delegate.findByIds(ids);
	}

	@Override
	public List<Transaction> findAll() {
		return delegate.findAll();
	}

	@Override
	public List<Transaction> findBatch(long afterId, int limit) {
		return delegate.findBatch(afterId, limit);
	}

	@Override
	public List<Transaction> findPendingBatch(long afterId, int limit) {
		return delegate.findPendingBatch(afterId, limit);
	}

	@Override
	public List<Transaction> findByFacts(Collection<FactLookup> lookups) {
		return delegate.findByFacts(lookups);
	}

	@Override
	public Optional<Transaction> findByEntryId(long entryId) {
		return delegate.findByEntryId(entryId);
	}

	@Override
	public List<Transaction> findByEntryIds(Collection<Long> entryIds) {
		return delegate.findByEntryIds(entryIds);
	}

	@Override
	public List<Transaction> findByAccount(long accountId) {
		return delegate.findByAccount(accountId);
	}

	@Override
	public List<Transaction> findOpeningCandidates(long accountId) {
		return delegate.findOpeningCandidates(accountId);
	}

	@Override
	public Optional<LocalDate> firstPostedOnExcept(long accountId, Collection<Long> excluded) {
		return delegate.firstPostedOnExcept(accountId, excluded);
	}

	@Override
	public List<Transaction> findOpeningBalances(long accountId) {
		return delegate.findOpeningBalances(accountId);
	}

	@Override
	public Set<Long> openingBalancesAmong(Collection<Long> ids) {
		return delegate.openingBalancesAmong(ids);
	}

	@Override
	public BigDecimal balance(long accountId, LocalDate date, BalanceMode mode) {
		return delegate.balance(accountId, date, mode);
	}

	@Override
	public boolean hasEntries(long accountId) {
		return delegate.hasEntries(accountId);
	}

	@Override
	public boolean hasEntriesAfter(long accountId, LocalDate date) {
		return delegate.hasEntriesAfter(accountId, date);
	}

	@Override
	public Map<LocalDate, BigDecimal> balances(long accountId, Collection<LocalDate> dates, BalanceMode mode) {
		return delegate.balances(accountId, dates, mode);
	}

	@Override
	public Optional<LocalDate> firstPostedOn(long accountId) {
		return delegate.firstPostedOn(accountId);
	}

	@Override
	public Optional<LocalDate> lastPostedOn(long accountId, LocalDate upTo) {
		return delegate.lastPostedOn(accountId, upTo);
	}

	@Override
	public Map<Long, Map<LocalDate, BigDecimal>> balancesOf(Map<Long, ? extends Collection<LocalDate>> datesByAccount,
			BalanceMode mode) {
		return delegate.balancesOf(datesByAccount, mode);
	}

	@Override
	public Map<Long, LocalDate> firstPostedOnOf(Collection<Long> accountIds) {
		return delegate.firstPostedOnOf(accountIds);
	}

	@Override
	public Map<Long, LocalDate> lastPostedOnOf(Collection<Long> accountIds, LocalDate upTo) {
		return delegate.lastPostedOnOf(accountIds, upTo);
	}

	@Override
	public Set<Long> accountsWithEntries(Collection<Long> accountIds) {
		return delegate.accountsWithEntries(accountIds);
	}

	private static AggregateKey key(long id) {
		return new AggregateKey(LedgerAggregates.TRANSACTION, id);
	}
}
