package dev.financas.ledger.application.transaction;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import dev.financas.ledger.domain.balance.BalanceMode;
import dev.financas.ledger.domain.transaction.Transaction;

/**
 * Port das transações do Livro, com os lançamentos. Os lançamentos de fato têm id estável: gravar
 * atualiza pelo id (juntar e separar só os mudam de transação) e nunca apaga um fato.
 */
public interface TransactionRepository {

	Optional<Transaction> findById(long id);

	/**
	 * As transações com data da operação entre {@code from} e {@code to} (inclusive), por data e
	 * id; com {@code accountId}, só as que têm lançamento nessa conta.
	 */
	List<Transaction> findByPeriod(LocalDate from, LocalDate to, Long accountId);

	/** Todas as transações com lançamento na conta. */
	List<Transaction> findByAccount(long accountId);

	/**
	 * Grava a transação: sem id, cria; com id, atualiza (ou recria com esse id, ao desfazer). Cada
	 * lançamento é gravado pelo id (sem id, criado); a contrapartida que saiu é apagada.
	 *
	 * @return a transação como ficou gravada
	 * @throws IllegalStateException se um lançamento de fato sairia sem ir para outra transação
	 */
	Transaction save(Transaction transaction);

	/** Apaga a transação e os lançamentos que ainda estão nela. */
	void delete(long id);

	/** A transação que é o saldo de abertura da conta, se houver. */
	Optional<Transaction> findOpeningBalance(long accountId);

	/** Grava uma transação nova como o saldo de abertura da conta (a atual já foi apagada). */
	Transaction saveOpeningBalance(long accountId, Transaction opening);

	/** O saldo da conta no fim do dia, no sinal do livro (como {@code Balance.of}). */
	BigDecimal balance(long accountId, LocalDate date, BalanceMode mode);

	/** A conta tem algum lançamento (de qualquer status)? */
	boolean hasEntries(long accountId);

	/** A conta tem lançamento não removido depois de {@code date}? */
	boolean hasEntriesAfter(long accountId, LocalDate date);
}
