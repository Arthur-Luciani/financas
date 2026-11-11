package dev.financas.ledger.application.transaction;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Objects;

import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import dev.financas.history.application.ChangeRecorder;
import dev.financas.history.application.Recorded;
import dev.financas.history.domain.ChangeCause;
import dev.financas.ledger.application.account.AccountRepository;
import dev.financas.ledger.domain.account.Account;
import dev.financas.ledger.domain.account.SystemAccount;
import dev.financas.ledger.domain.transaction.Channel;
import dev.financas.ledger.domain.transaction.ClassificationSource;
import dev.financas.ledger.domain.transaction.Entry;
import dev.financas.ledger.domain.transaction.EntryStatus;
import dev.financas.ledger.domain.transaction.ReportedCounterparty;
import dev.financas.ledger.domain.transaction.Transaction;

/**
 * Caso de uso: lançar à mão. O lançamento de fato numa conta acompanhada nasce contra "A
 * classificar" e, se a contrapartida veio junto, já é classificado como {@code MANUAL}, numa alteração só.
 */
@Component
public class RecordTransactionUseCase {

	private final TransactionRepository transactions;

	private final AccountRepository accounts;

	private final ChangeRecorder recorder;

	public RecordTransactionUseCase(TransactionRepository transactions, AccountRepository accounts,
			ChangeRecorder recorder) {
		this.transactions = transactions;
		this.accounts = accounts;
		this.recorder = recorder;
	}

	/**
	 * O pedido de registro de uma transação.
	 *
	 * @param amount           no sinal do livro: na conta corrente, negativo é saída
	 * @param date             a data da operação; nula = a do lançamento
	 * @param status           nulo = efetivado
	 * @param counterparty     quem está do outro lado, como o usuário informou; nula = ninguém
	 * @param counterAccountId a contrapartida; nula = fica pendente (e a classificação tenta
	 *                         classificar ao fim da alteração)
	 */
	public record Command(long accountId, BigDecimal amount, LocalDate postedOn, LocalDate date, EntryStatus status,
			Channel channel, String description, ReportedCounterparty counterparty, Long counterAccountId) {
	}

	/**
	 * Registra a transação e fecha a alteração.
	 *
	 * @return a transação como ficou depois da alteração (quem fecha a alteração pode tê-la classificado, ou
	 *         juntado com outra; ela mantém o id)
	 */
	@Transactional
	public Recorded<Transaction> execute(Command command) {
		Recorded<Transaction> recorded = record(command);
		return new Recorded<>(transactions.findExisting(recorded.value().id()), recorded.changeSetId());
	}

	private Recorded<Transaction> record(Command command) {
		return recorder.recorded(ChangeCause.TRANSACTION, () -> {
			Account account = accounts.findExisting(command.accountId());
			Entry fact = Entry.fact(account, command.amount(), command.postedOn(),
					Objects.requireNonNullElse(command.status(), EntryStatus.POSTED), command.channel(),
					command.description(), command.counterparty());
			Transaction tx = Transaction.pending(Objects.requireNonNullElse(command.date(), command.postedOn()), fact,
					accounts.findSystem(SystemAccount.SUSPENSE));
			String summary = "Lançamento à mão em " + account.name();
			if (command.counterAccountId() != null) {
				Account contra = accounts.findExisting(command.counterAccountId());
				tx = tx.classify(contra, ClassificationSource.MANUAL);
				summary += " → " + contra.name();
			}
			recorder.describe(summary);
			return transactions.save(tx);
		});
	}
}
