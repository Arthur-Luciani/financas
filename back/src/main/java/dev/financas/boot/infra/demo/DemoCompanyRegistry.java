package dev.financas.boot.infra.demo;

import java.time.Clock;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.Map;

import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

import dev.financas.boot.domain.demo.DemoLife;
import dev.financas.boot.domain.demo.DemoLife.CompanySpec;
import dev.financas.classification.application.company.CompanyRegistry;
import dev.financas.classification.domain.company.Company;
import dev.financas.sources.infra.pluggy.PluggyTranslator;

/**
 * O cadastro de empresas da demonstração (ADR-0041, item 7): no lugar da BrasilAPI, responde pelos CNPJs fictícios
 * da {@link DemoLife}, sem rede. CNPJ que a demonstração não conhece "não existe".
 */
@Component
@Profile(DemoEnvironment.PROFILE)
public class DemoCompanyRegistry implements CompanyRegistry {

	private final Map<String, CompanySpec> byCnpj = new HashMap<>();

	public DemoCompanyRegistry(Clock clock) {
		DemoLife life = DemoLife.generate(DemoGateway.SEED, LocalDate.now(clock.withZone(PluggyTranslator.ZONE)));
		for (CompanySpec spec : life.registry().companies()) {
			byCnpj.put(spec.document(), spec);
		}
	}

	@Override
	public Lookup lookup(String cnpj) {
		CompanySpec spec = byCnpj.get(cnpj);
		if (spec == null) {
			return new Lookup.NotFound();
		}
		return new Lookup.Found(new Company(cnpj, spec.tradeName(), spec.legalName(), spec.cnae(),
				spec.cnaeDescription()));
	}
}
