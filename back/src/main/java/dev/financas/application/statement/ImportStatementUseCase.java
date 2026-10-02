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

import dev.financas.application.history.ChangeCause;
import dev.financas.application.history.ChangeRecorder;
import dev.financas.application.transaction.AutoCategorizer;
import dev.financas.application.transaction.TransactionRepository;
import dev.financas.domain.statement.BalanceCheck;
import dev.financas.domain.statement.ParsedStatement;
import dev.financas.domain.statement.Statement;
import dev.financas.domain.statement.StatementLine;
import dev.financas.domain.transaction.Transaction;

/**
 * Caso de uso: importar o extrato mensal do banco.
 *
 * <ol>
 * <li>Le o arquivo ({@link StatementReader}).</li>
 * <li>Se o mes daquela conta ja foi importado, nao duplica nada ({@code ALREADY_IMPORTED}).
 * Se e o mesmo arquivo de um mes importado antes de o app guardar os extratos, guarda o
 * arquivo e o texto original das linhas que faltavam ({@code archived}; ADR-0010).</li>
 * <li>Confere os saldos; se nao baterem, nao grava nada ({@code BALANCE_MISMATCH}).</li>
 * <li>Grava o extrato, o arquivo e as transacoes numa unica transacao de banco e ja
 * categoriza o que da sozinho ({@link AutoCategorizer}); o resto vai para a fila de
 * revisao.</li>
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
	private final ChangeRecorder recorder;

	public ImportStatementUseCase(StatementReader statementReader, StatementRepository statementRepository,
			TransactionRepository transactionRepository, AutoCategorizer autoCategorizer,
			ChangeRecorder recorder) {
		this.statementReader = statementReader;
		this.statementRepository = statementRepository;
		this.transactionRepository = transactionRepository;
		this.autoCategorizer = autoCategorizer;
		this.recorder = recorder;
	}

	@Transactional
	public ImportResult execute(byte[] file) {
		return recorder.within(ChangeCause.IMPORT, () -> executeRecorded(file));
	}

	private ImportResult executeRecorded(byte[] file) {
		ParsedStatement parsed = statementReader.read(file);
		BalanceCheck balanceCheck = parsed.checkBalances();

		Optional<Statement> existing = statementRepository.findByAccountAndPeriod(parsed.account(), parsed.period());
		if (existing.isPresent()) {
			boolean archived = archiveIfMissing(existing.get(), parsed, file);
			return result(ImportResult.Status.ALREADY_IMPORTED, parsed, balanceCheck, List.of(), archived);
		}
		if (!balanceCheck.ok()) {
			return result(ImportResult.Status.BALANCE_MISMATCH, parsed, balanceCheck, List.of(), false);
		}

		Instant now = Instant.now();
		Statement statement = statementRepository.save(Statement.createNew(parsed, sha256(file), now));
		statementRepository.saveFile(statement.id(), file);
		List<Transaction> transactions = IntStream.range(0, parsed.lines().size())
			.mapToObj(i -> Transaction.fromStatementLine(statement.id(), i, parsed.lines().get(i), now))
			.toList();
		transactionRepository.saveAll(transactions);
		autoCategorizer.categorizePending();
		int pendingCount = (int) transactionRepository.findPending()
			.stream()
			.filter(t -> t.statementId() == statement.id())
			.count();

		recorder.describe("Import de " + parsed.period() + ": " + parsed.lines().size() + " transações, "
				+ pendingCount + " para revisar");
		return new ImportResult(ImportResult.Status.IMPORTED, parsed.account(), parsed.period(),
				parsed.openingBalance(), parsed.closingBalance(), parsed.lines().size(), pendingCount, balanceCheck,
				continuityWarnings(statement), true);
	}

	/**
	 * Mes importado antes de o app guardar os extratos: se e o mesmo arquivo (mesmo hash),
	 * guarda o arquivo e completa o texto original das linhas. Arquivo diferente nao mexe em
	 * nada (reler um mes e o "reprocessar", ADR-0010).
	 *
	 * @return se guardou o arquivo agora
	 */
	private boolean archiveIfMissing(Statement statement, ParsedStatement parsed, byte[] file) {
		if (!statement.fileHash().equals(sha256(file)) || statementRepository.findFile(statement.id()).isPresent()) {
			return false;
		}
		statementRepository.saveFile(statement.id(), file);
		List<Transaction> lines = transactionRepository.findByStatement(statement.id());
		if (lines.size() == parsed.lines().size()) {
			List<Transaction> completed = new ArrayList<>();
			for (Transaction t : lines) {
				StatementLine line = parsed.lines().get(t.sequence());
				if (t.rawText() == null && line.amount().compareTo(t.amount()) == 0
						&& line.postingDate().equals(t.date())) {
					completed.add(t.withRawText(line.rawText()));
				}
			}
			transactionRepository.saveAll(completed);
		}
		return true;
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
			List<ImportWarning> warnings, boolean archived) {
		return new ImportResult(status, parsed.account(), parsed.period(), parsed.openingBalance(),
				parsed.closingBalance(), parsed.lines().size(), 0, balanceCheck, warnings, archived);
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
