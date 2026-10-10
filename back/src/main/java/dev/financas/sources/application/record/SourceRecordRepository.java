package dev.financas.sources.application.record;

import java.util.List;

import dev.financas.sources.domain.record.SourceRecord;

/** Port dos registros de origem: só de inclusão. */
public interface SourceRecordRepository {

	/**
	 * Grava o registro, se for versão nova; a mesma versão já gravada é devolvida como está.
	 *
	 * @return o registro gravado, com id
	 */
	SourceRecord save(SourceRecord record);

	/** Os registros de transação da conexão que estão vinculados a um lançamento. */
	List<SourceRecord> findLinked(long connectionId);

	/** Os registros vinculados ao lançamento, do mais antigo ao mais novo. */
	List<SourceRecord> findByEntryId(long entryId);
}
