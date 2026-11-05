package dev.financas.classification.application.company;

import java.util.List;
import java.util.Set;

import dev.financas.classification.domain.company.CompanyEntry;

/** As consultas guardadas (port). */
public interface CompanyEntryRepository {

	/** Os CNPJs que já têm resposta guardada, inclusive os que "não existem". */
	Set<String> consulted();

	/** Esse CNPJ já tem resposta guardada? (sem ler a tabela inteira) */
	boolean exists(String cnpj);

	List<CompanyEntry> findAll();

	void save(CompanyEntry entry);
}
