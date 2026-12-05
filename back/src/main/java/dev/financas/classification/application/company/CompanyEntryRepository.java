package dev.financas.classification.application.company;

import java.util.Collection;
import java.util.List;
import java.util.Set;

import dev.financas.classification.domain.company.CompanyEntry;

/** As consultas guardadas (port). */
public interface CompanyEntryRepository {

	/** Os CNPJs que já têm resposta guardada, inclusive os que "não existem". */
	Set<String> consulted();

	/** Esse CNPJ já tem resposta guardada? (sem ler a tabela inteira) */
	boolean exists(String cnpj);

	/** A resposta guardada achou a empresa, mas sem a descrição do ramo (guardada antes da ficha, ADR-0046)? */
	boolean lacksActivity(String cnpj);

	List<CompanyEntry> findAll();

	/** As respostas guardadas destes CNPJs (os sem resposta não vêm). */
	List<CompanyEntry> findByCnpjs(Collection<String> cnpjs);

	/** Guarda a resposta; uma já guardada só ganha a descrição do ramo que faltava, nada mais muda. */
	void save(CompanyEntry entry);
}
