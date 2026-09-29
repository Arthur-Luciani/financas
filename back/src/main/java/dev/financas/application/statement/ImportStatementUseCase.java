package dev.financas.application.statement;

import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;
import java.util.stream.IntStream;

import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import dev.financas.application.transaction.AutoCategorizer;
import dev.financas.application.transaction.TransactionRepository;
import dev.financas.domain.statement.BalanceCheck;
import dev.financas.domain.statement.ParsedStatement;
import dev.financas.domain.statement.Statement;
import dev.financas.domain.transaction.Transaction;

/**
 * Caso de uso: importar o extrato mensal do banco.
 *
 * <ol>
 * <li>Le o arquivo ({@link StatementReader}).</li>
 * <li>Se o mes daquela conta ja foi importado, nao faz nada ({@code ALREADY_IMPORTED}) -
 * importar o mesmo extrato duas vezes nunca duplica transacoes.</li>
 * <li>Confere os saldos; se nao baterem, nao grava nada ({@code BALANCE_MISMATCH}).</li>
 * <li>Grava o extrato e as transacoes numa unica transacao de banco e ja categoriza o que
 * da sozinho ({@link AutoCategorizer}); o resto vai para a fila de revisao.</li>
 * <li>Compara com os extratos vizinhos ja importados e avisa se ha mes faltando ou saldo
 * que nao encadeia.</li>
 * </ol>
 */
@Component
public class ImportStatementUseCase {

	private final StatementReader statementReader;
	private final StatementRepository statementRepository;
	private final TransactionRepository transactionRepository;
	private final AutoCategorizer autoCategorizer;

	public ImportStatementUseCase(StatementReader statementReader, StatementRepository statementRepository,
			TransactionRepository transactionRepository, AutoCategorizer autoCategorizer) {
		this.statementReader = statementReader;
		this.statementRepository = statementRepository;
		this.transactionRepository = transactionRepository;
		this.autoCategorizer = autoCategorizer;
	}

	@Transactional
	public ImportResult execute(byte[] file) {
		ParsedStatement parsed = statementReader.read(file);
		BalanceCheck balanceCheck = parsed.checkBalances();

		if (statementRepository.findByAccountAndPeriod(parsed.account(), parsed.period()).isPresent()) {
			return result(ImportResult.Status.ALREADY_IMPORTED, parsed, balanceCheck, List.of());
		}
		if (!balanceCheck.ok()) {
			return result(ImportResult.Status.BALANCE_MISMATCH, parsed, balanceCheck, List.of());
		}

		Instant now = Instant.now();
		Statement statement = statementRepository.save(Statement.createNew(parsed, sha256(file), now));
		List<Transaction> transactions = IntStream.range(0, parsed.lines().size())
			.mapToObj(i -> Transaction.fromStatementLine(statement.id(), i, parsed.lines().get(i), now))
			.toList();
		transactionRepository.saveAll(transactions);
		autoCategorizer.categorizePending();
		int pendingCount = (int) transactionRepository.findPending()
			.stream()
			.filter(t -> t.statementId() == statement.id())
			.count();

		return new ImportResult(ImportResult.Status.IMPORTED, parsed.account(), parsed.period(),
				parsed.openingBalance(), parsed.closingBalance(), parsed.lines().size(), pendingCount, balanceCheck,
				continuityWarnings(statement));
	}

	private List<ImportWarning> continuityWarnings(Statement statement) {
		List<ImportWarning> warnings = new ArrayList<>();
		Optional<Statement> previous = statementRepository.findLatestBefore(statement.account(), statement.period());
		previous.flatMap(p -> gapBetween(p, statement)).ifPresent(warnings::add);
		Optional<Statement> next = statementRepository.findEarliestAfter(statement.account(), statement.period());
		next.flatMap(n -> gapBetween(statement, n)).ifPresent(warnings::add);
		return warnings;
	}

	private static Optional<ImportWarning> gapBetween(Statement earlier, Statement later) {
		if (later.continuesFrom(earlier)) {
			return Optional.empty();
		}
		if (earlier.period().plusMonths(1).equals(later.period())) {
			return Optional.of(new ImportWarning(ImportWarning.Type.BALANCE_GAP, earlier.period(), later.period()));
		}
		return Optional.of(new ImportWarning(ImportWarning.Type.MISSING_MONTHS, earlier.period().plusMonths(1),
				later.period().minusMonths(1)));
	}

	private static ImportResult result(ImportResult.Status status, ParsedStatement parsed, BalanceCheck balanceCheck,
			List<ImportWarning> warnings) {
		return new ImportResult(status, parsed.account(), parsed.period(), parsed.openingBalance(),
				parsed.closingBalance(), parsed.lines().size(), 0, balanceCheck, warnings);
	}

	private static String sha256(byte[] file) {
		try {
			return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(file));
		}
		catch (NoSuchAlgorithmException e) {
			throw new IllegalStateException("SHA-256 indisponivel na JVM", e);
		}
	}
}
