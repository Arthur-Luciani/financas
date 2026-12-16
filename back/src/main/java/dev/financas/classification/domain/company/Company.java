package dev.financas.classification.domain.company;

import java.util.Objects;
import java.util.regex.Pattern;

import org.jspecify.annotations.Nullable;

import dev.financas.classification.domain.payee.DisplayNames;

/**
 * O que o cadastro público de empresas diz de um CNPJ (ADR-0041): nome fantasia, razão social e o CNAE principal.
 * É fato externo, não decisão do usuário. Fantasia em branco conta como sem.
 *
 * @param cnpj      14 dígitos
 * @param tradeName o nome fantasia, ou nulo
 * @param legalName a razão social
 * @param cnae      o CNAE principal, 7 dígitos, ou nulo
 * @param cnaeDescription a descrição do CNAE principal (o ramo), ou nula; em branco conta como sem
 */
public record Company(String cnpj, String tradeName, String legalName, String cnae, @Nullable String cnaeDescription) {

	private static final Pattern CNPJ = Pattern.compile("\\d{14}");

	private static final Pattern CNAE = Pattern.compile("\\d{7}");

	/** Os dígitos da classe do CNAE (subclasse sem os dois últimos). */
	private static final int CLASS_LENGTH = 5;

	/** Uma resposta sem a descrição do ramo (a guardada antes da ficha, ADR-0046). */
	public Company(String cnpj, String tradeName, String legalName, String cnae) {
		this(cnpj, tradeName, legalName, cnae, null);
	}

	public Company {
		Objects.requireNonNull(cnpj, "cnpj must not be null");
		if (!CNPJ.matcher(cnpj).matches()) {
			throw new IllegalArgumentException("CNPJ precisa de 14 dígitos");
		}
		if (legalName == null || legalName.isBlank()) {
			throw new IllegalArgumentException("A empresa precisa de razão social");
		}
		if (tradeName != null && tradeName.isBlank()) {
			tradeName = null;
		}
		if (cnaeDescription != null && cnaeDescription.isBlank()) {
			cnaeDescription = null;
		}
		if (cnae != null && !CNAE.matcher(cnae).matches()) {
			throw new IllegalArgumentException("CNAE precisa de 7 dígitos");
		}
	}

	/** O nome para mostrar: a fantasia, senão a razão social, escrito pelo {@link DisplayNames}. */
	public String displayName() {
		return displayName(tradeName, legalName);
	}

	/**
	 * O nome para mostrar a partir das colunas guardadas, como {@link #displayName()}: a fantasia (em branco conta como
	 * sem), senão a razão social; nulo se nenhuma tem texto. É o que a lista de Favorecidos ordena no SQL (ADR-0055).
	 */
	public static @Nullable String displayName(@Nullable String tradeName, @Nullable String legalName) {
		String name = tradeName != null && !tradeName.isBlank() ? tradeName : legalName;
		return name == null || name.isBlank() ? null : DisplayNames.of(name.strip());
	}

	/** O ramo para mostrar, escrito pelo {@link DisplayNames}; nulo sem descrição. */
	public @Nullable String activity() {
		return cnaeDescription == null ? null : DisplayNames.of(cnaeDescription.strip());
	}

	/** A classe do CNAE principal (5 primeiros dígitos); vazia sem CNAE. */
	public String cnaeClass() {
		return cnae == null ? "" : cnae.substring(0, CLASS_LENGTH);
	}
}
