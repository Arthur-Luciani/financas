package dev.financas.application.history;

import java.time.YearMonth;
import java.util.List;
import java.util.Optional;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.annotation.Primary;
import org.springframework.stereotype.Component;

import dev.financas.application.transaction.TransactionRepository;
import dev.financas.domain.transaction.CategorySource;
import dev.financas.domain.transaction.Transaction;

/**
 * O repositorio de transacoes que os casos de uso recebem: grava pelo repositorio de
 * verdade e anota no historico o antes e o depois das decisoes de cada transacao ja
 * existente e, fora do import, dos fatos (linhas que mudam, entram ou saem ao reler o
 * extrato; ADR-0010).
 */
@Primary
@Component
class RecordingTransactionRepository implements TransactionRepository {

	private final TransactionRepository delegate;
	private final ChangeRecorder recorder;

	RecordingTransactionRepository(@Qualifier("jdbcTransactionRepository") TransactionRepository delegate,
			ChangeRecorder recorder) {
		this.delegate = delegate;
		this.recorder = recorder;
	}

	@Override
	public Transaction save(Transaction transaction) {
		Transaction before = transaction.id() == null ? null : delegate.findById(transaction.id()).orElse(null);
		Transaction saved = delegate.save(transaction);
		if (before != null) {
			recorder.transactionChanged(before, saved);
		}
		recorder.factsChanged(saved.id(), before, saved);
		return saved;
	}

	@Override
	public void deleteById(long id) {
		Optional<Transaction> before = delegate.findById(id);
		delegate.deleteById(id);
		before.ifPresent(t -> recorder.factsChanged(id, t, null));
	}

	@Override
	public Transaction restore(Transaction transaction) {
		Transaction restored = delegate.restore(transaction);
		recorder.factsChanged(restored.id(), null, restored);
		return restored;
	}

	@Override
	public List<Transaction> saveAll(List<Transaction> transactions) {
		return transactions.stream().map(this::save).toList();
	}

	@Override
	public Optional<Transaction> findById(long id) {
		return delegate.findById(id);
	}

	@Override
	public List<Transaction> findByPeriod(YearMonth period) {
		return delegate.findByPeriod(period);
	}

	@Override
	public List<Transaction> findPending() {
		return delegate.findPending();
	}

	@Override
	public List<Transaction> findByCategorySource(CategorySource source) {
		return delegate.findByCategorySource(source);
	}

	@Override
	public List<Transaction> findByStatement(long statementId) {
		return delegate.findByStatement(statementId);
	}

	@Override
	public List<Transaction> findAll() {
		return delegate.findAll();
	}
}
