package dev.financas.ledger.application.balance;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.List;

import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import dev.financas.history.application.ChangeRecorder;
import dev.financas.history.application.Recorded;
import dev.financas.history.domain.ChangeCause;
import dev.financas.ledger.application.account.AccountRepository;
import dev.financas.ledger.application.transaction.TransactionRepository;
import dev.financas.ledger.domain.account.Account;
import dev.financas.ledger.domain.balance.BalanceAssertion;
import dev.financas.ledger.domain.balance.BalanceCheck;
import dev.financas.ledger.domain.balance.Coverage;
import dev.financas.ledger.domain.balance.DateRange;
import dev.financas.ledger.domain.transaction.Transaction;

/**
 * Casos de uso das âncoras de saldo (ADR-0014, item 8): gravar uma (e recalcular o saldo de
 * abertura pela mais antiga) e listar as da conta, conferidas, com a cobertura.
 *
 * A âncora é fato (vem de uma fonte ou do usuário olhando o banco), não decisão, e não entra no
 * histórico. A alteração dela registra a troca do saldo de abertura que ela causa (sem troca, não há
 * alteração) e não se desfaz (ADR-0016).
 */
@Component
public class AnchorsUseCase {

	private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd/MM/yyyy");

	private final AccountRepository accounts;

	private final TransactionRepository transactions;

	private final BalanceAssertionRepository anchors;

	private final OpeningBalances openingBalances;

	private final ChangeRecorder recorder;

	public AnchorsUseCase(AccountRepository accounts, TransactionRepository transactions,
			BalanceAssertionRepository anchors, OpeningBalances openingBalances, ChangeRecorder recorder) {
		this.accounts = accounts;
		this.transactions = transactions;
		this.anchors = anchors;
		this.openingBalances = openingBalances;
		this.recorder = recorder;
	}

	/** As âncoras da conta por data, cada uma conferida contra o saldo calculado, e a cobertura. */
	public Anchors list(long accountId) {
		accounts.findExisting(accountId);
		List<Transaction> all = transactions.findByAccount(accountId);
		List<BalanceCheck> checks = anchors.findByAccount(accountId)
			.stream()
			.map(anchor -> BalanceCheck.of(anchor, all))
			.toList();
		return new Anchors(checks, Coverage.of(checks, Coverage.startOfData(accountId, all)));
	}

	/**
	 * Grava a âncora (a do mesmo dia é substituída) e recalcula o saldo de abertura pela âncora mais
	 * antiga: a abertura atual é trocada pela nova, ou apagada se os lançamentos já batem.
	 *
	 * @param balance no sinal do livro
	 */
	@Transactional
	public Recorded<Anchors> record(long accountId, LocalDate date, BigDecimal balance) {
		return record(accountId, date, balance, null);
	}

	/**
	 * Como {@link #record(long, LocalDate, BigDecimal)}, para a âncora que uma fonte informou.
	 *
	 * @param sourceRecordId o registro de origem do saldo; nulo se não há
	 */
	@Transactional
	public Recorded<Anchors> record(long accountId, LocalDate date, BigDecimal balance, Long sourceRecordId) {
		return recorder.recorded(ChangeCause.ANCHOR, () -> {
			Account account = accounts.findExisting(accountId);
			if (!account.ref().isTracked()) {
				throw new IllegalArgumentException("Âncora de saldo só numa conta sua acompanhada");
			}
			anchors.save(new BalanceAssertion(accountId, date, balance, sourceRecordId));
			recorder.describe("Âncora: " + account.name() + " em " + date.format(DATE));
			openingBalances.refresh(account);
			return list(accountId);
		});
	}

	/** As âncoras conferidas, por data, e os intervalos cobertos. */
	public record Anchors(List<BalanceCheck> checks, List<DateRange> coverage) {
	}
}
