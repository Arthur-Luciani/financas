package dev.financas.classification.domain.payee;

import java.util.Map;
import java.util.Optional;

import dev.financas.ledger.domain.transaction.ReportedCounterparty;

/**
 * O nome mostrado do favorecido, calculado num lugar só (ADR-0046, item 2): o apelido, senão o nome do CNPJ
 * (o fantasia ou a razão social, já escrito pelo {@link DisplayNames}), senão o nome que a fonte informa
 * (formatado), senão a descrição do lançamento. O CNPJ vale pelo identificador {@code DOCUMENT} do favorecido
 * cadastrado ou, sem cadastro, pelo documento da contraparte informada; CNPJ sem resposta ou "não existe" não
 * está no mapa e não conta.
 */
public final class PayeeNames {

	/** O nome e de onde ele vem. */
	public record Shown(String name, PayeeNameSource source) {
	}

	private PayeeNames() {
	}

	/**
	 * O nome do favorecido sem recorrer à descrição; vazio sem apelido, sem CNPJ com nome e sem nome informado.
	 *
	 * @param payee     o favorecido cadastrado; pode ser nulo
	 * @param reported  a contraparte informada; pode ser nula
	 * @param companies o nome da empresa por CNPJ completo (só dígitos)
	 */
	public static Optional<Shown> of(Payee payee, ReportedCounterparty reported, Map<String, String> companies) {
		if (payee != null && payee.nickname() != null) {
			return Optional.of(new Shown(payee.nickname(), PayeeNameSource.NICKNAME));
		}
		Optional<String> company = companyName(payee, reported, companies);
		if (company.isPresent()) {
			return Optional.of(new Shown(company.get(), PayeeNameSource.COMPANY));
		}
		if (reported != null && reported.name() != null && !reported.name().isBlank()) {
			return Optional.of(new Shown(DisplayNames.of(reported.name().strip()), PayeeNameSource.REPORTED));
		}
		return Optional.empty();
	}

	/** O nome do favorecido, com a descrição do lançamento como último recurso (nunca vazio, salvo descrição nula). */
	public static Shown orDescription(Payee payee, ReportedCounterparty reported, String description,
			Map<String, String> companies) {
		return of(payee, reported, companies)
			.orElseGet(() -> new Shown(DisplayNames.of(description), PayeeNameSource.REPORTED));
	}

	/** O nome da empresa, se cabe como nome mostrado (o limite do apelido); vazio se não cabe ou se é nulo. */
	public static Optional<String> fitting(String companyName) {
		return Optional.ofNullable(companyName).filter(PayeeNames::fits);
	}

	/** O nome da empresa cabe como nome mostrado (o limite do apelido)? */
	private static boolean fits(String name) {
		return name != null && name.length() <= Payee.MAX_NICKNAME_LENGTH;
	}

	private static Optional<String> companyName(Payee payee, ReportedCounterparty reported,
			Map<String, String> companies) {
		if (companies.isEmpty()) {
			return Optional.empty();
		}
		if (payee != null) {
			Optional<String> fromPayee = payee.identifiers()
				.stream()
				.filter(identifier -> identifier.companyBase().isPresent())
				.map(identifier -> companies.get(identifier.value()))
				.filter(PayeeNames::fits)
				.findFirst();
			if (fromPayee.isPresent()) {
				return fromPayee;
			}
		}
		if (reported != null) {
			String document = PayeeIdentifier.normalizedDocument(reported.document());
			if (document != null && fits(companies.get(document))) {
				return Optional.of(companies.get(document));
			}
		}
		return Optional.empty();
	}
}
