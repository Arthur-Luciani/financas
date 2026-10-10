package dev.financas.sources.application.record;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

import org.springframework.stereotype.Component;

import dev.financas.ledger.application.transaction.TransactionRepository;
import dev.financas.ledger.domain.transaction.Entry;
import dev.financas.ledger.domain.transaction.EntryStatus;
import dev.financas.ledger.domain.transaction.Transaction;
import dev.financas.sources.domain.reconciliation.LinkedFact;
import dev.financas.sources.domain.record.SourceRecord;

/** Os lançamentos de fato de uma conta do Livro que já vieram de uma conexão: o que a conciliação conhece. */
@Component
public class LinkedFacts {

	private final SourceRecordRepository records;

	private final TransactionRepository transactions;

	public LinkedFacts(SourceRecordRepository records, TransactionRepository transactions) {
		this.records = records;
		this.transactions = transactions;
	}

	public List<LinkedFact> of(long connectionId, long accountId) {
		Map<Long, List<SourceRecord>> byEntry = records.findLinked(connectionId)
			.stream()
			.collect(Collectors.groupingBy(SourceRecord::entryId));
		List<LinkedFact> linked = new ArrayList<>();
		for (Transaction tx : transactions.findByAccount(accountId)) {
			for (Entry fact : tx.facts()) {
				List<SourceRecord> recordsOfFact = byEntry.get(fact.id());
				if (fact.account().id() == accountId && recordsOfFact != null) {
					Set<String> externalIds = new HashSet<>();
					Set<String> providerIds = new HashSet<>();
					for (SourceRecord record : recordsOfFact) {
						externalIds.add(record.externalId());
						if (record.providerId() != null) {
							providerIds.add(record.providerId());
						}
					}
					linked.add(new LinkedFact(fact, externalIds, providerIds, tx.facts().size() > 1));
				}
			}
		}
		return linked;
	}

	/** A data do pendente mais antigo da conta que ainda não foi efetivado nem removido. */
	public Optional<LocalDate> oldestOpenPending(long connectionId, long accountId) {
		return of(connectionId, accountId).stream()
			.map(LinkedFact::entry)
			.filter(entry -> entry.status() == EntryStatus.PENDING)
			.map(Entry::postedOn)
			.min(LocalDate::compareTo);
	}
}
