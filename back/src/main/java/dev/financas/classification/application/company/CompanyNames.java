package dev.financas.classification.application.company;

import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.springframework.stereotype.Component;

import dev.financas.classification.domain.classifier.Candidates;
import dev.financas.classification.domain.company.CompanyEntry;
import dev.financas.classification.domain.company.Company;
import dev.financas.classification.domain.payee.Payee;
import dev.financas.classification.domain.payee.PayeeIdentifier;

/**
 * O nome que o cadastro de empresas dá aos CNPJs dos favorecidos (ADR-0041, item 3): só leitura da resposta
 * guardada, só dos CNPJs pedidos (ADR-0052, item 6). Quem não tem resposta, ou tem "não existe", não tem nome.
 */
@Component
public class CompanyNames {

	private final CompanyEntryRepository entries;

	public CompanyNames(CompanyEntryRepository entries) {
		this.entries = entries;
	}

	/**
	 * A classe do CNAE principal (5 dígitos) por CNPJ completo, das respostas guardadas com CNAE destes CNPJs
	 * (ADR-0041, item 4).
	 */
	public Map<String, String> activityClasses(Collection<String> cnpjs) {
		Map<String, String> byCnpj = new HashMap<>();
		for (CompanyEntry entry : entries.findByCnpjs(cnpjs)) {
			entry.found().filter(company -> !company.cnaeClass().isEmpty()).ifPresent(company -> byCnpj.put(company.cnpj(), company.cnaeClass()));
		}
		return byCnpj;
	}

	/** Os nomes destes CNPJs completos, para o {@code PayeeNames} (ADR-0046). */
	public Map<String, String> byCnpj(Collection<String> cnpjs) {
		return load(cnpjs).byCnpj();
	}

	/** Os nomes dos CNPJs do favorecido. */
	public Map<String, String> of(Payee payee) {
		return byCnpj(Candidates.cnpjs(List.of(payee), List.of()));
	}

	/** Os nomes guardados destes CNPJs, para consultar vários favorecidos numa leitura só. */
	public Names load(Collection<String> cnpjs) {
		Map<String, String> byCnpj = new HashMap<>();
		Map<String, Company> companies = new HashMap<>();
		for (CompanyEntry entry : entries.findByCnpjs(cnpjs)) {
			entry.found().ifPresent(company -> {
				byCnpj.put(company.cnpj(), company.displayName());
				companies.put(company.cnpj(), company);
			});
		}
		return new Names(byCnpj, companies);
	}

	/** Os nomes por CNPJ completo. */
	public record Names(Map<String, String> byCnpj, Map<String, Company> companies) {

		/** A empresa do primeiro CNPJ do favorecido que tem resposta guardada; vazia sem ela. */
		public Optional<Company> companyOf(Payee payee) {
			if (payee == null) {
				return Optional.empty();
			}
			return payee.identifiers()
				.stream()
				.filter(identifier -> identifier.companyBase().isPresent())
				.map(PayeeIdentifier::value)
				.map(companies::get)
				.filter(company -> company != null)
				.findFirst();
		}

		/** O nome do primeiro CNPJ do favorecido que tem resposta guardada; vazio sem ela. */
		public Optional<String> of(Payee payee) {
			if (payee == null) {
				return Optional.empty();
			}
			return payee.identifiers()
				.stream()
				.filter(identifier -> identifier.companyBase().isPresent())
				.map(PayeeIdentifier::value)
				.map(byCnpj::get)
				.filter(name -> name != null)
				.findFirst();
		}
	}
}
