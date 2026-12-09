package dev.financas.ledger.application.transaction;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import dev.financas.history.application.ChangeRecorder;
import dev.financas.history.application.Recorded;
import dev.financas.history.domain.ChangeCause;
import dev.financas.ledger.application.account.AccountRepository;
import dev.financas.ledger.domain.account.Account;
import dev.financas.ledger.domain.transaction.Allocation;
import dev.financas.ledger.domain.transaction.ClassificationSource;
import dev.financas.ledger.domain.transaction.Transaction;

/**
 * Caso de uso: classificar (trocar a contrapartida por uma conta) ou dividir (várias
 * contrapartidas) uma transação. A API classifica sempre como {@code MANUAL}.
 */
@Component
public class ClassifyTransactionUseCase {

	private final TransactionRepository transactions;

	private final AccountRepository accounts;

	private final ChangeRecorder recorder;

	public ClassifyTransactionUseCase(TransactionRepository transactions, AccountRepository accounts,
			ChangeRecorder recorder) {
		this.transactions = transactions;
		this.accounts = accounts;
		this.recorder = recorder;
	}

	/** Uma parte da divisão, com o valor no sinal do livro (num gasto, positivo). */
	public record Part(long accountId, @Nullable BigDecimal amount) {
	}

	@Transactional
	public Recorded<Transaction> classify(long id, long accountId) {
		return recorder.recorded(ChangeCause.TRANSACTION, () -> {
			Transaction tx = transactions.findExisting(id);
			transactions.requireNotOpeningBalance(id);
			Account contra = accounts.findExisting(accountId);
			recorder.describe("Classificar: " + contra.name());
			return transactions.save(tx.classify(contra, ClassificationSource.MANUAL));
		});
	}

	@Transactional
	public Recorded<Transaction> split(long id, List<Part> parts) {
		return recorder.recorded(ChangeCause.TRANSACTION, () -> {
			Transaction tx = transactions.findExisting(id);
			transactions.requireNotOpeningBalance(id);
			// as contas das partes numa leitura só (#565, etapa 7)
			Map<Long, Account> byId = accounts.findByIds(parts.stream().map(Part::accountId).toList())
				.stream()
				.collect(Collectors.toMap(Account::id, Function.identity()));
			List<Allocation> allocations = parts.stream().map(part -> {
				Account account = byId.get(part.accountId());
				if (account == null) {
					throw new NoSuchElementException("A conta " + part.accountId() + " não existe");
				}
				return new Allocation(account, part.amount());
			}).toList();
			recorder.describe("Dividir: "
					+ allocations.stream().map(a -> a.account().name()).collect(Collectors.joining(", ")));
			return transactions.save(tx.split(allocations, ClassificationSource.MANUAL));
		});
	}
}
