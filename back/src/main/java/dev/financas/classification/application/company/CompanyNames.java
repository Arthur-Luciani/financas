package dev.financas.classification.application.company;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

import org.springframework.stereotype.Component;

import dev.financas.classification.domain.company.CompanyEntry;
import dev.financas.classification.domain.payee.Payee;
import dev.financas.classification.domain.payee.PayeeIdentifier;

/**
 * O nome que o cadastro de empresas dá aos CNPJs dos favorecidos (ADR-0041, item 3): só leitura da resposta
 * guardada. Quem não tem resposta, ou tem "não existe", não tem nome.
 */
@Component
public class CompanyNames {

	private final CompanyEntryRepository entries;

	public CompanyNames(CompanyEntryRepository entries) {
		this.entries = entries;
	}

	/** A classe do CNAE principal (5 dígitos) por CNPJ completo, das respostas guardadas com CNAE (ADR-0041, item 4). */
	public Map<String, String> activityClasses() {
		Map<String, String> byCnpj = new HashMap<>();
		for (CompanyEntry entry : entries.findAll()) {
			entry.found().filter(company -> !company.cnaeClass().isEmpty()).ifPresent(company -> byCnpj.put(company.cnpj(), company.cnaeClass()));
		}
		return byCnpj;
	}

	/** Os nomes por CNPJ completo, para o {@code PayeeNames} (ADR-0046). */
	public Map<String, String> byCnpj() {
		return load().byCnpj();
	}

	/** Os nomes guardados, para consultar vários favorecidos numa leitura só. */
	public Names load() {
		Map<String, String> byCnpj = new HashMap<>();
		for (CompanyEntry entry : entries.findAll()) {
			entry.found().ifPresent(company -> byCnpj.put(company.cnpj(), company.displayName()));
		}
		return new Names(byCnpj);
	}

	/** Os nomes por CNPJ completo. */
	public record Names(Map<String, String> byCnpj) {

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
