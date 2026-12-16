package dev.financas.classification.domain.payee;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;
import java.util.Set;

import org.junit.jupiter.api.Test;

import dev.financas.ledger.domain.transaction.PersonType;
import dev.financas.ledger.domain.transaction.ReportedCounterparty;

class PayeeNamesTest {

	private static final String CNPJ = "12345678000195";

	private static final Map<String, String> EMPRESAS = Map.of(CNPJ, "Cafeteria Grão Dourado");

	private final Payee comCnpj = new Payee(1L, Set.of(PayeeIdentifier.document(CNPJ), PayeeIdentifier.name("CAFE GRAO")),
			null);

	private static ReportedCounterparty informada(String nome, String documento) {
		return new ReportedCounterparty(nome, documento, PersonType.COMPANY, null);
	}

	@Test
	void theNicknameBeatsTheCompanyName() {
		Payee comApelido = comCnpj.withNickname("Café da esquina");

		assertThat(PayeeNames.of(comApelido, informada("CAFE GRAO", CNPJ), EMPRESAS))
			.contains(new PayeeNames.Shown("Café da esquina", PayeeNameSource.NICKNAME));
	}

	@Test
	void theCompanyNameBeatsTheReportedName() {
		assertThat(PayeeNames.of(comCnpj, informada("CAFETERIA GRAO DOURADO", null), EMPRESAS))
			.contains(new PayeeNames.Shown("Cafeteria Grão Dourado", PayeeNameSource.COMPANY));
	}

	@Test
	void withoutACompanyTheReportedNameIsFormatted() {
		assertThat(PayeeNames.of(comCnpj, informada("CAFETERIA GRAO DOURADO", null), Map.of()))
			.contains(new PayeeNames.Shown("Cafeteria Grao Dourado", PayeeNameSource.REPORTED));
	}

	@Test
	void withoutAPayeeTheReportedDocumentFindsTheCompany() {
		assertThat(PayeeNames.of(null, informada("CAFE GRAO", "12.345.678/0001-95"), EMPRESAS))
			.contains(new PayeeNames.Shown("Cafeteria Grão Dourado", PayeeNameSource.COMPANY));
	}

	@Test
	void aCnpjWithoutAnswerDoesNotCount() {
		assertThat(PayeeNames.of(comCnpj, informada("CAFE GRAO", CNPJ), Map.of("99999999000191", "Outra")))
			.contains(new PayeeNames.Shown("Cafe Grao", PayeeNameSource.REPORTED));
	}

	@Test
	void withNoNameAtAllTheDescriptionIsTheLastResort() {
		assertThat(PayeeNames.of(null, null, EMPRESAS)).isEmpty();
		assertThat(PayeeNames.orDescription(null, null, "TARIFA MENSAL", EMPRESAS))
			.isEqualTo(new PayeeNames.Shown("Tarifa Mensal", PayeeNameSource.REPORTED));
	}

	@Test
	void aCompanyNameTooLongToBeANicknameDoesNotCount() {
		Map<String, String> longa = Map.of(CNPJ, "N".repeat(Payee.MAX_NICKNAME_LENGTH + 1));

		assertThat(PayeeNames.of(comCnpj, informada("CAFE GRAO", CNPJ), longa))
			.contains(new PayeeNames.Shown("Cafe Grao", PayeeNameSource.REPORTED));
	}

	@Test
	void aCompanyNameFitsUpToTheNicknameLength() {
		assertThat(PayeeNames.fitting("Cafe Grao")).contains("Cafe Grao");
		assertThat(PayeeNames.fitting("N".repeat(Payee.MAX_NICKNAME_LENGTH))).isPresent();
		assertThat(PayeeNames.fitting("N".repeat(Payee.MAX_NICKNAME_LENGTH + 1))).isEmpty();
		assertThat(PayeeNames.fitting(null)).isEmpty();
	}
}
