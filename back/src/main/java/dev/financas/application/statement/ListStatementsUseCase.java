package dev.financas.application.statement;

import java.time.Instant;
import java.time.YearMonth;
import java.util.Comparator;
import java.util.List;

import org.springframework.stereotype.Component;

import dev.financas.application.transaction.TransactionRepository;
import dev.financas.domain.statement.Statement;

/** Caso de uso: a tela Extratos - os meses importados e se o PDF original esta guardado. */
@Component
public class ListStatementsUseCase {

	private final StatementRepository statementRepository;
	private final TransactionRepository transactionRepository;

	public ListStatementsUseCase(StatementRepository statementRepository, TransactionRepository transactionRepository) {
		this.statementRepository = statementRepository;
		this.transactionRepository = transactionRepository;
	}

	/** @param hasFile o PDF esta guardado (da para reler o mes) */
	public record Entry(long id, String account, YearMonth period, Instant importedAt, int transactionCount,
			boolean hasFile) {
	}

	/** Do mes mais recente para o mais antigo. */
	public List<Entry> execute() {
		return statementRepository.findAll()
			.stream()
			.sorted(Comparator.comparing(Statement::period).reversed())
			.map(s -> new Entry(s.id(), s.account(), s.period(), s.importedAt(),
					transactionRepository.findByStatement(s.id()).size(),
					statementRepository.findFile(s.id()).isPresent()))
			.toList();
	}
}
