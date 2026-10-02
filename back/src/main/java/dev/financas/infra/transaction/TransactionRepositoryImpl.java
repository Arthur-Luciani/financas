package dev.financas.infra.transaction;

import java.time.YearMonth;
import java.util.List;
import java.util.Optional;

import org.springframework.data.jdbc.core.JdbcAggregateTemplate;
import org.springframework.stereotype.Repository;

import dev.financas.application.transaction.TransactionRepository;
import dev.financas.domain.transaction.CategorySource;
import dev.financas.domain.transaction.Transaction;

/** Implementacao do port {@link TransactionRepository} via Spring Data JDBC. */
@Repository("jdbcTransactionRepository")
class TransactionRepositoryImpl implements TransactionRepository {

	private final SpringDataTransactionRepository jdbcRepository;
	private final JdbcAggregateTemplate template;

	TransactionRepositoryImpl(SpringDataTransactionRepository jdbcRepository, JdbcAggregateTemplate template) {
		this.jdbcRepository = jdbcRepository;
		this.template = template;
	}

	@Override
	public void deleteById(long id) {
		jdbcRepository.deleteById(id);
	}

	/** {@code insert} grava com o id que a transacao ja tem (o save trataria como atualizacao). */
	@Override
	public Transaction restore(Transaction transaction) {
		return TransactionMapper.toDomain(template.insert(TransactionMapper.toEntity(transaction)));
	}

	@Override
	public Transaction save(Transaction transaction) {
		return TransactionMapper.toDomain(jdbcRepository.save(TransactionMapper.toEntity(transaction)));
	}

	/**
	 * Um save por transacao em vez de {@code jdbcRepository.saveAll}: o Spring Data JDBC
	 * faz insert em lote no saveAll, e com lote o driver do SQLite nao devolve as PKs
	 * geradas ("After saving the identifier must not be null"). O volume (dezenas por mes)
	 * nao justifica nada mais elaborado; a atomicidade vem do {@code @Transactional} do
	 * caso de uso.
	 */
	@Override
	public List<Transaction> saveAll(List<Transaction> transactions) {
		return transactions.stream().map(this::save).toList();
	}

	@Override
	public Optional<Transaction> findById(long id) {
		return jdbcRepository.findById(id).map(TransactionMapper::toDomain);
	}

	@Override
	public List<Transaction> findByPeriod(YearMonth period) {
		return jdbcRepository.findPostedBetween(period.atDay(1).toString(), period.atEndOfMonth().toString())
			.stream()
			.map(TransactionMapper::toDomain)
			.toList();
	}

	@Override
	public List<Transaction> findPending() {
		return jdbcRepository.findPending().stream().map(TransactionMapper::toDomain).toList();
	}

	@Override
	public List<Transaction> findByCategorySource(CategorySource source) {
		return jdbcRepository.findByCategorySource(source.name()).stream().map(TransactionMapper::toDomain).toList();
	}

	@Override
	public List<Transaction> findByStatement(long statementId) {
		return jdbcRepository.findByStatement(statementId).stream().map(TransactionMapper::toDomain).toList();
	}

	@Override
	public List<Transaction> findAll() {
		return jdbcRepository.findAllOrdered().stream().map(TransactionMapper::toDomain).toList();
	}
}
