package dev.financas.infra.statement;

import java.time.YearMonth;
import java.util.List;
import java.util.Optional;

import org.springframework.stereotype.Repository;

import dev.financas.application.statement.StatementRepository;
import dev.financas.domain.statement.Statement;

/** Implementacao do port {@link StatementRepository} via Spring Data JDBC. */
@Repository
class StatementRepositoryImpl implements StatementRepository {

	private final SpringDataStatementRepository jdbcRepository;

	StatementRepositoryImpl(SpringDataStatementRepository jdbcRepository) {
		this.jdbcRepository = jdbcRepository;
	}

	@Override
	public Statement save(Statement statement) {
		return StatementMapper.toDomain(jdbcRepository.save(StatementMapper.toEntity(statement)));
	}

	@Override
	public Optional<Statement> findByAccountAndPeriod(String account, YearMonth period) {
		return jdbcRepository.findByAccountAndPeriod(account, period.toString()).map(StatementMapper::toDomain);
	}

	@Override
	public Optional<Statement> findLatestBefore(String account, YearMonth period) {
		return jdbcRepository.findLatestBefore(account, period.toString()).map(StatementMapper::toDomain);
	}

	@Override
	public Optional<Statement> findEarliestAfter(String account, YearMonth period) {
		return jdbcRepository.findEarliestAfter(account, period.toString()).map(StatementMapper::toDomain);
	}

	@Override
	public List<Statement> findAll() {
		return jdbcRepository.findAllOrdered().stream().map(StatementMapper::toDomain).toList();
	}
}
