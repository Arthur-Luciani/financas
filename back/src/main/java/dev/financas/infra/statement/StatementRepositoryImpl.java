package dev.financas.infra.statement;

import java.time.Instant;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Optional;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import dev.financas.application.statement.StatementRepository;
import dev.financas.domain.statement.Statement;

/**
 * Implementacao do port {@link StatementRepository} via Spring Data JDBC. O arquivo do
 * extrato ({@code statement_file}) vai por {@link JdbcClient}: e so um BLOB por extrato,
 * sem agregado.
 */
@Repository
class StatementRepositoryImpl implements StatementRepository {

	private final SpringDataStatementRepository jdbcRepository;
	private final JdbcClient jdbc;

	StatementRepositoryImpl(SpringDataStatementRepository jdbcRepository, JdbcClient jdbc) {
		this.jdbcRepository = jdbcRepository;
		this.jdbc = jdbc;
	}

	@Override
	public void saveFile(long statementId, byte[] content) {
		jdbc.sql("""
				INSERT OR REPLACE INTO statement_file (statement_id, content, size, stored_at)
				VALUES (:id, :content, :size, :now)""")
			.param("id", statementId)
			.param("content", content)
			.param("size", content.length)
			.param("now", DateTimeFormatter.ISO_INSTANT.format(Instant.now()))
			.update();
	}

	@Override
	public Optional<byte[]> findFile(long statementId) {
		return jdbc.sql("SELECT content FROM statement_file WHERE statement_id = :id")
			.param("id", statementId)
			.query(byte[].class)
			.optional();
	}

	@Override
	public boolean hasFile(long statementId) {
		return jdbc.sql("SELECT EXISTS (SELECT 1 FROM statement_file WHERE statement_id = :id)")
			.param("id", statementId)
			.query(Boolean.class)
			.single();
	}

	@Override
	public Statement save(Statement statement) {
		return StatementMapper.toDomain(jdbcRepository.save(StatementMapper.toEntity(statement)));
	}

	@Override
	public Optional<Statement> findById(long id) {
		return jdbcRepository.findById(id).map(StatementMapper::toDomain);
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
