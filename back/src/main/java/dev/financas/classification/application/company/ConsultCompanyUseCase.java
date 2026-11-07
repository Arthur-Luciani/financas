package dev.financas.classification.application.company;

import java.time.Clock;

import org.springframework.stereotype.Service;

import dev.financas.classification.application.Reclassifier;
import dev.financas.classification.application.payee.PayeeRepository;
import dev.financas.classification.domain.company.CompanyEntry;
import dev.financas.classification.domain.payee.PayeeIdentifier;

/**
 * A consulta de um CNPJ (ADR-0041, ADR-0045), chamada pelo evento {@code PayeeDocumentAdded}. Relê o estado: com resposta
 * guardada, ou sem nenhum favorecido com o CNPJ, não faz nada. Guarda "achou" e "não existe"; no "indisponível" lança
 * {@link CompanyRegistryUnavailable}, e a publicação espera a fonte voltar. Não passa por lote: a resposta é fato externo.
 */
@Service
public class ConsultCompanyUseCase {

	private final PayeeRepository payees;

	private final CompanyEntryRepository entries;

	private final CompanyRegistry registry;

	private final Clock clock;

	private final Reclassifier reclassifier;

	public ConsultCompanyUseCase(PayeeRepository payees, CompanyEntryRepository entries, CompanyRegistry registry,
			Clock clock, Reclassifier reclassifier) {
		this.reclassifier = reclassifier;
		this.payees = payees;
		this.entries = entries;
		this.registry = registry;
		this.clock = clock;
	}

	/**
	 * Consulta o CNPJ e guarda a resposta, se ainda for preciso.
	 *
	 * @throws CompanyRegistryUnavailable se a BrasilAPI não respondeu
	 */
	public void execute(String cnpj) {
		if (entries.exists(cnpj) || !payees.existsWithIdentifier(PayeeIdentifier.document(cnpj))) {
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
