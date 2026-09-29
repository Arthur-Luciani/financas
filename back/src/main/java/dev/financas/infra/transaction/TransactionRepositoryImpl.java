package dev.financas.infra.transaction;

import java.time.YearMonth;
import java.util.List;

import org.springframework.stereotype.Repository;

import dev.financas.application.transaction.TransactionRepository;
import dev.financas.domain.transaction.Transaction;

/** Implementacao do port {@link TransactionRepository} via Spring Data JDBC. */
@Repository
class TransactionRepositoryImpl implements TransactionRepository {

	private final SpringDataTransactionRepository jdbcRepository;

	TransactionRepositoryImpl(SpringDataTransactionRepository jdbcRepository) {
		this.jdbcRepository = jdbcRepository;
	}

	/**
	 * Um insert por transacao em vez de {@code jdbcRepository.saveAll}: o Spring Data JDBC
	 * faz insert em lote no saveAll, e com lote o driver do SQLite nao devolve as PKs
	 * geradas ("After saving the identifier must not be null"). O volume (dezenas por mes)
	 * nao justifica nada mais elaborado; a atomicidade vem do {@code @Transactional} do
	 * caso de uso.
	 */
	@Override
	public List<Transaction> saveAll(List<Transaction> transactions) {
		return transactions.stream()
			.map(t -> TransactionMapper.toDomain(jdbcRepository.save(TransactionMapper.toEntity(t))))
			.toList();
	}

	@Override
	public List<Transaction> findByPeriod(YearMonth period) {
		return jdbcRepository.findPostedBetween(period.atDay(1).toString(), period.atEndOfMonth().toString())
			.stream()
			.map(TransactionMapper::toDomain)
			.toList();
	}
}
