package dev.financas.application.statement;

import java.time.YearMonth;
import java.util.List;
import java.util.Optional;

import dev.financas.domain.statement.Statement;

/** Port de persistencia de {@link Statement}, implementado por {@code infra.statement}. */
public interface StatementRepository {

	Statement save(Statement statement);

	Optional<Statement> findById(long id);

	Optional<Statement> findByAccountAndPeriod(String account, YearMonth period);

	/** Extrato mais recente da conta com periodo anterior a {@code period}. */
	Optional<Statement> findLatestBefore(String account, YearMonth period);

	/** Extrato mais antigo da conta com periodo posterior a {@code period}. */
	Optional<Statement> findEarliestAfter(String account, YearMonth period);

	/** Todos os extratos importados, de todas as contas, em ordem de periodo. */
	List<Statement> findAll();

	/** Guarda o arquivo do extrato como foi enviado (ADR-0010). */
	void saveFile(long statementId, byte[] content);

	/** O arquivo guardado do extrato; vazio se o mes foi importado antes de guardar. */
	Optional<byte[]> findFile(long statementId);

	/** O arquivo do extrato esta guardado? (sem carregar o PDF) */
	boolean hasFile(long statementId);
}
