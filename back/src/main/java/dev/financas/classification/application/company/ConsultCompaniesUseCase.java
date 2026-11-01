package dev.financas.classification.application.company;

import java.time.Clock;
import java.util.LinkedHashSet;
import java.util.Set;

import org.springframework.stereotype.Service;

import dev.financas.classification.application.payee.PayeeRepository;
import dev.financas.classification.domain.company.CompanyEntry;
import dev.financas.classification.domain.payee.Payee;
import dev.financas.classification.domain.payee.PayeeIdentifier;

/**
 * Uma rodada da consulta de CNPJ (ADR-0041, item 2): os CNPJs completos dos favorecidos sem resposta guardada, até
 * {@link #MAX_PER_ROUND}, um de cada vez. Guarda "achou" e "não existe"; no "indisponível" para sem gravar, e a
 * rodada seguinte retoma. Não passa por lote: a resposta é fato externo.
 */
@Service
public class ConsultCompaniesUseCase {

	public static final int MAX_PER_ROUND = 30;

	private final PayeeRepository payees;

	private final CompanyEntryRepository entries;

	private final CompanyRegistry registry;

	private final Clock clock;

	public ConsultCompaniesUseCase(PayeeRepository payees, CompanyEntryRepository entries, CompanyRegistry registry,
			Clock clock) {
		this.payees = payees;
		this.entries = entries;
		this.registry = registry;
		this.clock = clock;
	}

	/**
	 * O resultado de uma rodada.
	 *
	 * @param consulted quantos CNPJs ganharam resposta guardada
	 * @param stoppedBy o motivo, se a rodada parou por indisponível; senão nulo
	 * @param more verdadeiro se a rodada parou no teto com mais CNPJs pendentes (ADR-0043)
	 */
	public record Round(int consulted, @org.jspecify.annotations.Nullable String stoppedBy, boolean more) {
	}

	public Round round() {
		Set<String> done = entries.consulted();
		Set<String> pending = new LinkedHashSet<>();
		for (Payee payee : payees.findAll()) {
			for (PayeeIdentifier identifier : payee.identifiers()) {
				if (identifier.companyBase().isPresent() && !done.contains(identifier.value())) {
					pending.add(identifier.value());
				}
			}
		}
		int consulted = 0;
		for (String cnpj : pending) {
			if (consulted >= MAX_PER_ROUND) {
				return new Round(consulted, null, true);
			}
			switch (registry.lookup(cnpj)) {
				case CompanyRegistry.Lookup.Found found ->
					entries.save(CompanyEntry.found(found.company(), clock.instant()));
				case CompanyRegistry.Lookup.NotFound ignored ->
					entries.save(CompanyEntry.notFound(cnpj, clock.instant()));
				case CompanyRegistry.Lookup.Unavailable unavailable -> {
					return new Round(consulted, unavailable.reason(), false);
				}
			}
			consulted++;
		}
		return new Round(consulted, null, false);
	}
}
