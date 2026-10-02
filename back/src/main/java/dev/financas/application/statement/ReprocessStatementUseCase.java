package dev.financas.application.statement;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.NoSuchElementException;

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
 * Caso de uso: reler um extrato a partir do arquivo guardado, com o leitor atual (ADR-0010,
 * entrega 4) - para corrigir um erro de leitura sem perder as decisoes.
 *
 * <ul>
 * <li>{@link #preview}: o que mudaria, sem gravar nada.</li>
 * <li>{@link #apply}: num lote so ({@code REPROCESS}), as linhas que casaram ficam com os
 * fatos novos e as decisoes de antes; as novas entram pendentes (e passam pela
 * categorizacao automatica); as que sumiram saem. O historico guarda os fatos de antes,
 * entao da para desfazer.</li>
 * </ul>
 *
 * So rele se o arquivo e o mesmo mes da mesma conta e os saldos batem com os gravados.
 */
@Component
public class ReprocessStatementUseCase {

	private final StatementReader statementReader;
	private final StatementRepository statementRepository;
	private final TransactionRepository transactionRepository;
	private final AutoCategorizer autoCategorizer;
	private final ChangeRecorder recorder;

	public ReprocessStatementUseCase(StatementReader statementReader, StatementRepository statementRepository,
			TransactionRepository transactionRepository, AutoCategorizer autoCategorizer, ChangeRecorder recorder) {
		this.statementReader = statementReader;
		this.statementRepository = statementRepository;
		this.transactionRepository = transactionRepository;
		this.autoCategorizer = autoCategorizer;
		this.recorder = recorder;
	}

	public enum Status {
		/** da para aplicar (pode nao haver mudanca) */
		OK,
		/** o mes foi importado antes de o app guardar o arquivo: reenvie o PDF */
		NO_FILE,
		/** a releitura nao bate com os saldos gravados */
		BALANCE_MISMATCH
	}

	public enum Change {
		CHANGED, ADDED, REMOVED
	}

	/** O que o extrato diz de uma linha (para a tela comparar). */
	public record Facts(LocalDate date, String description, String counterparty, BigDecimal amount, String rawText) {

		static Facts of(Transaction t) {
			return new Facts(t.date(), t.description(), t.counterparty(), t.amount(), t.rawText());
		}

		static Facts of(StatementLine l) {
			return new Facts(l.postingDate(), l.description(), l.counterparty(), l.amount(), l.rawText());
		}
	}

	/** @param transactionId nulo para linha nova */
	public record LineDiff(Change change, Long transactionId, Facts before, Facts after) {
	}

	/** @param unchanged quantas linhas nao mudam */
	public record Preview(long statementId, YearMonth period, Status status, int lineCount, int unchanged,
			List<LineDiff> diffs) {
	}

	public Preview preview(long statementId) {
		Statement statement = find(statementId);
		return plan(statement).preview;
	}

	/** @return quantas transacoes mudaram, entraram ou sairam */
	@Transactional
	public int apply(long statementId) {
		Statement statement = find(statementId);
		Planned planned = plan(statement);
		if (planned.preview.status() != Status.OK) {
			throw new IllegalStateException(switch (planned.preview.status()) {
				case NO_FILE -> "Este mês foi importado antes de o app guardar o PDF. Reenvie o PDF pelo Importar.";
				case BALANCE_MISMATCH -> "A releitura não bate com os saldos gravados deste mês; nada foi alterado.";
				case OK -> "";
			});
		}
		StatementMatcher.Plan plan = planned.plan;
		boolean anything = !plan.added().isEmpty() || !plan.removed().isEmpty()
				|| plan.kept().stream().anyMatch(StatementMatcher.Kept::changed);
		if (!anything) {
			return 0;
		}
		return recorder.within(ChangeCause.REPROCESS, () -> {
			for (Transaction t : plan.removed()) {
				transactionRepository.deleteById(t.id());
			}
			// a posicao no extrato e unica: as que mudam de lugar passam por uma temporaria
			int temp = 0;
			for (StatementMatcher.Kept k : plan.kept()) {
				if (k.transaction().sequence() != k.index()) {
					transactionRepository.save(k.transaction().withSequence(-(++temp)));
				}
			}
			for (StatementMatcher.Kept k : plan.kept()) {
				if (k.changed()) {
					Transaction now = transactionRepository.findById(k.transaction().id()).orElseThrow();
					transactionRepository.save(now.withFacts(k.index(), k.line()));
				}
			}
			Instant now = Instant.now();
			for (int index : plan.added()) {
				transactionRepository.save(Transaction.fromStatementLine(statement.id(), index,
						planned.parsed.lines().get(index), now));
			}
			autoCategorizer.categorizePending();
			// a categorizacao automatica descreve o lote; o resumo da releitura vale
			recorder.describe(summary(statement.period(), planned.preview.diffs()));
			return planned.preview.diffs().size();
		});
	}

	private record Planned(Preview preview, StatementMatcher.Plan plan, ParsedStatement parsed) {
	}

	private Planned plan(Statement statement) {
		byte[] file = statementRepository.findFile(statement.id()).orElse(null);
		if (file == null) {
			return new Planned(new Preview(statement.id(), statement.period(), Status.NO_FILE, 0, 0, List.of()), null,
					null);
		}
		ParsedStatement parsed = statementReader.read(file);
		BalanceCheck check = parsed.checkBalances();
		boolean sameStatement = parsed.account().equals(statement.account()) && parsed.period().equals(statement.period())
				&& parsed.openingBalance().compareTo(statement.openingBalance()) == 0
				&& parsed.closingBalance().compareTo(statement.closingBalance()) == 0;
		if (!check.ok() || !sameStatement) {
			return new Planned(new Preview(statement.id(), statement.period(), Status.BALANCE_MISMATCH,
					parsed.lines().size(), 0, List.of()), null, parsed);
		}

		List<Transaction> existing = transactionRepository.findByStatement(statement.id());
		StatementMatcher.Plan plan = StatementMatcher.match(existing, parsed.lines());
		List<LineDiff> diffs = new ArrayList<>();
		int unchanged = 0;
		for (StatementMatcher.Kept k : plan.kept()) {
			// mudar so de posicao, ou so completar o texto original que faltava (meses
			// importados antes de guardar), nao e diferenca para o usuario
			Transaction t = k.transaction();
			boolean onlyMissingRawText = t.rawText() == null && t.withRawText(k.line().rawText()).hasFactsOf(k.line());
			if (t.hasFactsOf(k.line()) || onlyMissingRawText) {
				unchanged++;
			}
			else {
				diffs.add(new LineDiff(Change.CHANGED, k.transaction().id(), Facts.of(k.transaction()),
						Facts.of(k.line())));
			}
		}
		for (int index : plan.added()) {
			diffs.add(new LineDiff(Change.ADDED, null, null, Facts.of(parsed.lines().get(index))));
		}
		for (Transaction t : plan.removed()) {
			diffs.add(new LineDiff(Change.REMOVED, t.id(), Facts.of(t), null));
		}
		diffs.sort(Comparator.comparing(d -> (d.after() != null ? d.after() : d.before()).date()));
		Preview preview = new Preview(statement.id(), statement.period(), Status.OK, parsed.lines().size(), unchanged,
				diffs);
		return new Planned(preview, plan, parsed);
	}

	private static String summary(YearMonth period, List<LineDiff> diffs) {
		long changed = diffs.stream().filter(d -> d.change() == Change.CHANGED).count();
		long added = diffs.stream().filter(d -> d.change() == Change.ADDED).count();
		long removed = diffs.stream().filter(d -> d.change() == Change.REMOVED).count();
		List<String> parts = new ArrayList<>();
		if (changed > 0) {
			parts.add(changed + (changed == 1 ? " corrigida" : " corrigidas"));
		}
		if (added > 0) {
			parts.add(added + (added == 1 ? " nova" : " novas"));
		}
		if (removed > 0) {
			parts.add(removed + (removed == 1 ? " removida" : " removidas"));
		}
		return "Releitura de " + period + ": "
				+ (parts.isEmpty() ? "texto original completado" : String.join(", ", parts));
	}

	private Statement find(long statementId) {
		return statementRepository.findById(statementId)
			.orElseThrow(() -> new NoSuchElementException("Extrato " + statementId + " não existe"));
	}
}
