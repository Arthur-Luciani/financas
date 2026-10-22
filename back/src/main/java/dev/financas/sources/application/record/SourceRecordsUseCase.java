package dev.financas.sources.application.record;

import java.util.List;
import java.util.NoSuchElementException;

import org.springframework.stereotype.Component;

import dev.financas.ledger.application.transaction.TransactionRepository;
import dev.financas.sources.domain.record.SourceRecord;

/** Caso de uso: os registros de origem de um lançamento ("como veio do banco", na sidebar). */
@Component
public class SourceRecordsUseCase {

	private final SourceRecordRepository records;

	private final TransactionRepository transactions;

	public SourceRecordsUseCase(SourceRecordRepository records, TransactionRepository transactions) {
		this.records = records;
		this.transactions = transactions;
	}

	/**
	 * Lista os registros de origem de um lançamento.
	 *
	 * @return do mais antigo ao mais novo; vazio num lançamento que não veio de uma fonte
	 * @throws NoSuchElementException se o lançamento não existe
	 */
	public List<SourceRecord> ofEntry(long entryId) {
		if (transactions.findByEntryId(entryId).isEmpty()) {
			throw new NoSuchElementException("O lançamento " + entryId + " não existe");
		}
		return records.findByEntryId(entryId);
	}
}
