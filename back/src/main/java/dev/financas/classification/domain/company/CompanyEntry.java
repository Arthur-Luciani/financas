package dev.financas.classification.domain.company;

import java.time.Instant;
import java.util.Objects;
import java.util.Optional;

/**
 * Uma consulta guardada: a empresa que o cadastro devolveu, ou "não existe" (guardado para não consultar de novo).
 * Fato externo, sem alteração (ADR-0041, item 1).
 */
public record CompanyEntry(String cnpj, Company company, Instant consultedAt) {

	public CompanyEntry {
		Objects.requireNonNull(cnpj, "cnpj must not be null");
		Objects.requireNonNull(consultedAt, "consultedAt must not be null");
		if (company != null && !company.cnpj().equals(cnpj)) {
			throw new IllegalArgumentException("A empresa é de outro CNPJ");
		}
	}

	public static CompanyEntry found(Company company, Instant at) {
		return new CompanyEntry(company.cnpj(), company, at);
	}

	public static CompanyEntry notFound(String cnpj, Instant at) {
		return new CompanyEntry(cnpj, null, at);
	}

	public Optional<Company> found() {
		return Optional.ofNullable(company);
	}
}
