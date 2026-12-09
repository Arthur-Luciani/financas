package dev.financas.ledger.application.transaction;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.Optional;
import java.util.Set;

import dev.financas.ledger.domain.balance.BalanceMode;
import dev.financas.ledger.domain.transaction.Transaction;

/**
 * Port das transações do Livro, com os lançamentos. Os lançamentos de fato têm id estável: gravar
 * atualiza pelo id (juntar e separar só os mudam de transação) e nunca apaga um fato.
 */
public interface TransactionRepository {

	Optional<Transaction> findById(long id);

	/**
	 * A transação com esse id.
	 *
	 * @throws NoSuchElementException se não existe
	 */
	default Transaction findExisting(long id) {
		return findById(id).orElseThrow(() -> new NoSuchElementException("A transação " + id + " não existe"));
	}

	/** É o saldo de abertura de alguma conta? */
	default boolean isOpeningBalance(long id) {
		return !openingBalancesAmong(List.of(id)).isEmpty();
	}

	/** As que são o saldo de abertura de alguma conta, entre as dadas: uma consulta só (#565). */
	Set<Long> openingBalancesAmong(Collection<Long> ids);

	/**
	 * O saldo de abertura é calculado pela âncora (ADR-0014, item 8): não se classifica, divide nem
	 * junta à mão.
	 *
	 * @throws IllegalStateException se a transação é um saldo de abertura
	 */
	default void requireNotOpeningBalance(long id) {
		requireNoneIsOpeningBalance(List.of(id));
	}

	/**
	 * Nenhuma das dadas é saldo de abertura (o mesmo de {@link #requireNotOpeningBalance}), numa consulta só.
	 *
	 * @throws IllegalStateException se alguma é um saldo de abertura
	 */
	default void requireNoneIsOpeningBalance(Collection<Long> ids) {
		if (!openingBalancesAmong(ids).isEmpty()) {
			throw new IllegalStateException("O saldo de abertura é calculado pela âncora e não muda à mão");
		}
	}

	/**
	 * As transações com data da operação entre {@code from} e {@code to} (inclusive), por data e
	 * id; com {@code accountId}, só as que têm lançamento nessa conta.
	 */
	List<Transaction> findByPeriod(LocalDate from, LocalDate to, Long accountId);

	/** As transações com esses ids (as que não existem ficam de fora), por data e id. */
	List<Transaction> findByIds(Collection<Long> ids);

	/** Todas as transações, por data e id. Quem passa por todas lê em lotes ({@link #findBatch}). */
	List<Transaction> findAll();

	/**
	 * Um lote de quem passa por todas (#558, etapa 5): as transações de id maior que {@code afterId}, por id, até
	 * {@code limit}. O próximo lote começa depois do maior id deste (a paginação pela chave, sem {@code OFFSET}).
	 */
	List<Transaction> findBatch(long afterId, int limit);

	/** Um lote das pendentes (com lançamento em "A classificar"), como {@link #findBatch}. */
	List<Transaction> findPendingBatch(long afterId, int limit);

	/**
	 * As transações com um lançamento de fato na conta, com o valor exato e o dia até {@code upTo} (inclusive), por data
	 * e id: as candidatas a original de uma devolução.
	 */
	default List<Transaction> findByFact(long accountId, BigDecimal amount, LocalDate upTo) {
		return findByFacts(List.of(new FactLookup(accountId, amount, upTo)));
	}

	/**
	 * As transações de {@link #findByFact} de todas as procuras juntas, sem repetir, por data e id: numa consulta por
	 * pedaço de procuras, e não uma por devolução (#565).
	 */
	List<Transaction> findByFacts(Collection<FactLookup> lookups);

	/** Uma procura de {@link #findByFact}: a conta, o valor exato e o último dia. */
	record FactLookup(long accountId, BigDecimal amount, LocalDate upTo) {
	}

	/** A transação que tem o lançamento (de fato ou contrapartida), se houver. */
	Optional<Transaction> findByEntryId(long entryId);

	/** As transações que têm algum destes lançamentos (de fato ou contrapartida), cada uma uma vez. */
	List<Transaction> findByEntryIds(Collection<Long> entryIds);

	/** Todas as transações com lançamento na conta. */
	List<Transaction> findByAccount(long accountId);

	/**
	 * Grava a transação: sem id, cria; com id, atualiza (ou recria com esse id, ao desfazer). Cada
	 * lançamento é gravado pelo id (sem id, criado); a contrapartida que saiu é apagada.
	 *
	 * @return a transação como ficou gravada
	 * @throws IllegalStateException se um lançamento de fato sairia sem ir para outra transação
	 */
	default Transaction save(Transaction transaction) {
		return saveAll(List.of(transaction), List.of()).getFirst();
	}

	/**
	 * Grava e apaga transações de uma vez, como juntar (grava a que fica, apaga a absorvida) e
	 * separar (grava as partes). Um lançamento de fato pode mudar de transação, desde que as duas
	 * estejam nesta gravação; nenhum estado intermediário é lido.
	 *
	 * @return as transações gravadas, na ordem de {@code transactions}
	 * @throws IllegalStateException se um fato sairia sem ir para outra transação, ou viria de uma
	 *                               transação fora desta gravação
	 */
	List<Transaction> saveAll(List<Transaction> transactions, Collection<Long> deletedIds);

	/** Apaga a transação e os lançamentos que ainda estão nela. */
	default void delete(long id) {
		saveAll(List.of(), List.of(id));
	}

	/** As transações que são o saldo de abertura da conta: nenhuma ou uma (o recálculo acerta o resto). */
	List<Transaction> findOpeningBalances(long accountId);

	/**
	 * As transações da conta que têm um lançamento em "Saldo inicial": as candidatas a saldo de abertura (a forma
	 * exata fica com {@code OpeningBalance.isOpening}), poucas por conta.
	 */
	List<Transaction> findOpeningCandidates(long accountId);

	/** Grava a transação como o saldo de abertura da conta: a nova, ou a atual mudada no lugar. */
	Transaction saveOpeningBalance(long accountId, Transaction opening);

	/** O saldo da conta no fim do dia, no sinal do livro (como {@code Balance.of}). */
	BigDecimal balance(long accountId, LocalDate date, BalanceMode mode);

	/** A conta tem algum lançamento (de qualquer status)? */
	boolean hasEntries(long accountId);

	/** A conta tem lançamento não removido depois de {@code date}? */
	boolean hasEntriesAfter(long accountId, LocalDate date);

	/**
	 * O saldo da conta no fim de cada dia, como {@link #balance}, numa consulta só (#558, etapa 3: a conferência das
	 * âncoras de uma conta).
	 */
	Map<LocalDate, BigDecimal> balances(long accountId, Collection<LocalDate> dates, BalanceMode mode);

	/** O primeiro dia com lançamento não removido na conta (como {@code Coverage.startOfData}); vazio se não há. */
	Optional<LocalDate> firstPostedOn(long accountId);

	/** Como {@link #firstPostedOn(long)}, sem os lançamentos das transações {@code excluded}. */
	Optional<LocalDate> firstPostedOnExcept(long accountId, Collection<Long> excluded);

	/** O último dia com lançamento (de qualquer status) na conta até {@code upTo}, inclusive; vazio se não há. */
	Optional<LocalDate> lastPostedOn(long accountId, LocalDate upTo);

	/**
	 * Os saldos de várias contas, cada uma nas suas datas, como {@link #balances(long, Collection, BalanceMode)}, numa
	 * consulta por pedaço (#565, etapa 8: o patrimônio, o Início e o Mês sem uma consulta por conta). A conta sem data
	 * não entra.
	 */
	Map<Long, Map<LocalDate, BigDecimal>> balancesOf(Map<Long, ? extends Collection<LocalDate>> datesByAccount,
			BalanceMode mode);

	/** {@link #firstPostedOn(long)} de várias contas numa consulta por pedaço; a conta sem lançamento não entra. */
	Map<Long, LocalDate> firstPostedOnOf(Collection<Long> accountIds);

	/** {@link #lastPostedOn(long, LocalDate)} de várias contas numa consulta por pedaço; a conta sem lançamento não entra. */
	Map<Long, LocalDate> lastPostedOnOf(Collection<Long> accountIds, LocalDate upTo);

	/** As contas dadas que têm algum lançamento (de qualquer status), numa consulta por pedaço de ids. */
	Set<Long> accountsWithEntries(Collection<Long> accountIds);
}
