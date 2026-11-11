package dev.financas.classification.application.company;

import java.time.Clock;

import org.springframework.stereotype.Service;

import dev.financas.classification.application.Reclassifier;
import dev.financas.classification.domain.company.CompanyEntry;
import dev.financas.ledger.domain.transaction.ReportedCounterparty;

/**
 * A consulta de um CNPJ (ADR-0041, ADR-0045, ADR-0046), chamada pelos eventos {@code PayeeDocumentAdded} e
 * {@code CounterpartyDocumentReported}. Relê o estado: com resposta guardada, não faz nada; favorecido cadastrado não é
 * exigido, o CNPJ de toda contraparte que chega vale uma consulta. Guarda "achou" e "não existe"; no "indisponível" lança
 * {@link CompanyRegistryUnavailable}, e a publicação espera a fonte voltar. Não passa por alteração: a resposta é fato externo.
 */
@Service
public class ConsultCompanyUseCase {

	private final CompanyEntryRepository entries;

	private final CompanyRegistry registry;

	private final Clock clock;

	private final Reclassifier reclassifier;

	public ConsultCompanyUseCase(CompanyEntryRepository entries, CompanyRegistry registry,
			Clock clock, Reclassifier reclassifier) {
		this.reclassifier = reclassifier;
		this.entries = entries;
		this.registry = registry;
		this.clock = clock;
	}

	/**
	 * Completa o ramo da empresa achada cuja resposta foi guardada sem ele (a tarefa {@code cnpj-ramo}, ADR-0046): consulta
	 * de novo uma vez e só preenche a descrição. Sem resposta guardada ou já com o ramo, não faz nada.
	 *
	 * @throws CompanyRegistryUnavailable se a BrasilAPI não respondeu
	 */
	public void completeActivity(String cnpj) {
		if (!entries.lacksActivity(cnpj)) {
			return;
		}
		switch (registry.lookup(cnpj)) {
			case CompanyRegistry.Lookup.Found found -> entries.save(CompanyEntry.found(found.company(), clock.instant()));
			case CompanyRegistry.Lookup.NotFound ignored -> {
			}
			case CompanyRegistry.Lookup.Unavailable unavailable -> throw new CompanyRegistryUnavailable(unavailable.reason());
		}
	}

	/**
	 * Consulta o CNPJ e guarda a resposta, se ainda for preciso.
	 *
	 * @throws CompanyRegistryUnavailable se a BrasilAPI não respondeu
	 */
	public void execute(String cnpj) {
		if (ReportedCounterparty.completeCnpj(cnpj) == null || entries.exists(cnpj)) {
			return;
		}
		switch (registry.lookup(cnpj)) {
			case CompanyRegistry.Lookup.Found found -> {
				entries.save(CompanyEntry.found(found.company(), clock.instant()));
				// o nome da empresa passou a valer: as resoluções gravadas o acompanham (ADR-0046, item 3)
				reclassifier.refreshResolutionsOfCnpj(cnpj);
			}
			case CompanyRegistry.Lookup.NotFound ignored -> entries.save(CompanyEntry.notFound(cnpj, clock.instant()));
			case CompanyRegistry.Lookup.Unavailable unavailable -> throw new CompanyRegistryUnavailable(unavailable.reason());
		}
	}
}
