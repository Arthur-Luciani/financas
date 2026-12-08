package dev.financas.ledger.application.transaction;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;

import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import dev.financas.history.application.ChangeRecorder;
import dev.financas.history.domain.ChangeCause;
import dev.financas.ledger.application.account.AccountRepository;
import dev.financas.ledger.domain.account.Account;
import dev.financas.ledger.domain.account.SystemAccount;
import dev.financas.ledger.domain.transaction.Channel;
import dev.financas.ledger.domain.transaction.Entry;
import dev.financas.ledger.domain.transaction.EntryRole;
import dev.financas.ledger.domain.transaction.EntryStatus;
import dev.financas.ledger.domain.transaction.ReportedCounterparty;
import dev.financas.ledger.domain.transaction.Transaction;

/**
 * Casos de uso dos lançamentos de fato que vêm de uma fonte (ADR-0014, itens 3 e 8): a transação
 * nova, que nasce pendente de classificação, e a revisão do fato, que nunca é recusada e mantém as
 * decisões. Gravam na alteração aberta (a sincronização) ou numa alteração de fonte, que não se desfaz.
 *
 * A fonte não muda a data da operação da transação: só a data do lançamento acompanha a fonte.
 */
@Component
public class SourceFactsUseCase {

	private final TransactionRepository transactions;

	private final AccountRepository accounts;

	private final ChangeRecorder recorder;

	public SourceFactsUseCase(TransactionRepository transactions, AccountRepository accounts, ChangeRecorder recorder) {
		this.transactions = transactions;
		this.accounts = accounts;
		this.recorder = recorder;
	}

	/** O fato como a fonte o vê. */
	public record Fact(BigDecimal amount, LocalDate postedOn, EntryStatus status, Channel channel, String description,
			ReportedCounterparty counterparty) {
	}

	/** Um fato novo e a mensagem que veio com ele (nula = nenhuma). */
	public record Arrival(Fact fact, String suggestedNote) {
	}

	/** O fato {@code entryId} passa a dizer {@code fact}. */
	public record Revision(long entryId, Fact fact) {
	}

	/**
	 * O que a sincronização de uma conta grava (#565, etapa 4): as transações novas ({@link #arrive}), as revisões
	 * ({@link #revise}) e as remoções ({@link #remove}) de uma vez. A conta e "A classificar" são lidas uma vez, as
	 * transações revisadas e removidas numa leitura só (pelos lançamentos), e tudo é gravado num {@code saveAll}. Duas
	 * revisões na mesma transação (os fatos de uma junção) se somam, como uma depois da outra.
	 *
	 * @return as transações novas, gravadas e com o id do fato, na ordem de {@code arrivals}
	 */
	@Transactional
	public List<Transaction> applyAll(long accountId, List<Arrival> arrivals, List<Revision> revisions,
			List<Long> removals) {
		return recorder.within(ChangeCause.SYNC, () -> {
			if (arrivals.isEmpty() && revisions.isEmpty() && removals.isEmpty()) {
				return List.<Transaction>of();
			}
			Account suspense = accounts.findSystem(SystemAccount.SUSPENSE);
			List<Transaction> created = new ArrayList<>();
			if (!arrivals.isEmpty()) {
				Account account = accounts.findExisting(accountId);
				for (Arrival arrival : arrivals) {
					Fact fact = arrival.fact();
					Entry entry = Entry.fact(account, fact.amount(), fact.postedOn(), fact.status(), fact.channel(),
							fact.description(), fact.counterparty());
					created.add(Transaction.pending(fact.postedOn(), entry, suspense).withNote(arrival.suggestedNote()));
				}
			}
			Map<Long, Transaction> changed = changed(revisions, removals, suspense);
			List<Transaction> all = new ArrayList<>(created);
			all.addAll(changed.values());
			return transactions.saveAll(all, List.of()).subList(0, created.size());
		});
	}

	/** As transações revisadas e removidas, lidas numa leitura só, com os fatos já mudados (por id da transação). */
	private Map<Long, Transaction> changed(List<Revision> revisions, Collection<Long> removals, Account suspense) {
		Set<Long> entryIds = new LinkedHashSet<>(removals);
		revisions.forEach(revision -> entryIds.add(revision.entryId()));
		Map<Long, Transaction> byId = new LinkedHashMap<>();
		if (entryIds.isEmpty()) {
			return byId;
		}
		Map<Long, Long> transactionOf = new HashMap<>();
		for (Transaction tx : transactions.findByEntryIds(entryIds)) {
			byId.put(tx.id(), tx);
			tx.entries()
				.stream()
				.filter(entry -> entryIds.contains(entry.id()))
				.forEach(entry -> transactionOf.put(entry.id(), tx.id()));
		}
		for (Revision revision : revisions) {
			revise(byId, transactionOf, revision.entryId(), old -> revision.fact(), suspense);
		}
		for (long entryId : removals) {
			revise(byId, transactionOf, entryId, old -> new Fact(old.amount(), old.postedOn(), EntryStatus.REMOVED,
					old.channel(), old.description(), old.counterparty()), suspense);
		}
		return byId;
	}

	private static void revise(Map<Long, Transaction> byId, Map<Long, Long> transactionOf, long entryId,
			Function<Entry, Fact> next, Account suspense) {
		Long txId = transactionOf.get(entryId);
		if (txId == null) {
			throw new IllegalArgumentException("O lançamento " + entryId + " não existe");
		}
		Transaction tx = byId.get(txId);
		Entry old = tx.entries().stream().filter(entry -> Objects.equals(entry.id(), entryId)).findFirst().orElseThrow();
		Fact fact = next.apply(old);
		Entry revised = new Entry(null, old.account(), fact.amount(), fact.postedOn(), fact.status(), EntryRole.FACT,
				fact.channel(), fact.description(), fact.counterparty());
		byId.put(txId, tx.reviseFact(entryId, revised, suspense));
	}

	/**
	 * Transação nova vinda da fonte: o fato contra "A classificar" (quem fecha a alteração tenta
	 * classificá-la).
	 *
	 * @param suggestedNote a mensagem que veio com o pagamento, como anotação; nula = nenhuma
	 * @return a transação gravada, com o id do fato
	 */
	@Transactional
	public Transaction arrive(long accountId, Fact fact, String suggestedNote) {
		return recorder.within(ChangeCause.SYNC, () -> {
			Account account = accounts.findExisting(accountId);
			Entry entry = Entry.fact(account, fact.amount(), fact.postedOn(), fact.status(), fact.channel(),
					fact.description(), fact.counterparty());
			Transaction tx = Transaction.pending(fact.postedOn(), entry, accounts.findSystem(SystemAccount.SUSPENSE))
				.withNote(suggestedNote);
			return transactions.save(tx);
		});
	}

	/** O fato passa a dizer o que a fonte diz agora; a conta e as decisões ficam. */
	@Transactional
	public Transaction revise(long entryId, Fact fact) {
		return recorder.within(ChangeCause.SYNC, () -> {
			Transaction tx = transactions.findByEntryId(entryId)
				.orElseThrow(() -> new IllegalArgumentException("O lançamento " + entryId + " não existe"));
			Entry old = tx.entries().stream().filter(entry -> entry.id() == entryId).findFirst().orElseThrow();
			Entry revised = new Entry(null, old.account(), fact.amount(), fact.postedOn(), fact.status(), EntryRole.FACT,
					fact.channel(), fact.description(), fact.counterparty());
			return transactions.save(tx.reviseFact(entryId, revised, accounts.findSystem(SystemAccount.SUSPENSE)));
		});
	}

	/** O fato sumiu da fonte: fica marcado como removido (pode voltar), com o resto como estava. */
	@Transactional
	public Transaction remove(long entryId) {
		return recorder.within(ChangeCause.SYNC, () -> {
			Entry old = transactions.findByEntryId(entryId)
				.flatMap(tx -> tx.entries().stream().filter(entry -> entry.id() == entryId).findFirst())
				.orElseThrow(() -> new IllegalArgumentException("O lançamento " + entryId + " não existe"));
			return revise(entryId, new Fact(old.amount(), old.postedOn(), EntryStatus.REMOVED, old.channel(),
					old.description(), old.counterparty()));
		});
	}
}
