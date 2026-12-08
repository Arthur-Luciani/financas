package dev.financas.sources.application.record;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import dev.financas.sources.domain.record.SourceRecord;

/** Port dos registros de origem: só de inclusão. */
public interface SourceRecordRepository {

	/**
	 * Grava o registro, se for versão nova; a mesma versão já gravada é devolvida como está.
	 *
	 * @return o registro gravado, com id
	 */
	SourceRecord save(SourceRecord record);

	/**
	 * Grava de uma vez, na ordem dada, os registros que forem versão nova; a mesma versão já gravada fica como está. Não
	 * relê nada: quem precisa do id do registro usa {@link #save} (#565, etapa 4).
	 */
	void saveAll(List<SourceRecord> records);

	/**
	 * A data do lançamento de fato pendente mais antigo da conta que veio da conexão (ainda não efetivado nem removido),
	 * numa consulta só, sem carregar as transações.
	 */
	Optional<LocalDate> oldestOpenPending(long connectionId, long accountId);

	/** Os registros de transação da conexão que estão vinculados a um lançamento. */
	List<SourceRecord> findLinked(long connectionId);

	/** Os registros vinculados ao lançamento, do mais antigo ao mais novo. */
	List<SourceRecord> findByEntryId(long entryId);
}
