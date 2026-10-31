package dev.financas.classification.domain.payee;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

import dev.financas.classification.domain.payee.PayeeIdentifier.Kind;
import dev.financas.ledger.domain.transaction.CounterpartyAccount;
import dev.financas.ledger.domain.transaction.PersonType;
import dev.financas.ledger.domain.transaction.ReportedCounterparty;

class PayeeIdentifierTest {

	@Test
	void documentKeepsOnlyDigitsAndTheMask() {
		assertThat(PayeeIdentifier.document("123.456.789-01").value()).isEqualTo("12345678901");
		assertThat(PayeeIdentifier.document("***.456.789-**").value()).isEqualTo("***456789**");
		assertThat(PayeeIdentifier.document("12.345.678/0001-90").value()).isEqualTo("12345678000190");
	}

	@Test
	void accountIgnoresLeadingZerosAndPunctuation() {
		PayeeIdentifier a = PayeeIdentifier.account(new CounterpartyAccount("033", "0001", "12345-6"));
		PayeeIdentifier b = PayeeIdentifier.account(new CounterpartyAccount("33", "1", "123456"));

		assertThat(a).isEqualTo(b);
		assertThat(a.value()).isEqualTo("33|1|123456");
	}

	@Test
	void nameIsTheNormalizedKey() {
		assertThat(PayeeIdentifier.name("Beltrano  Augusto")).isEqualTo(new PayeeIdentifier(Kind.NAME, "BELTRANO AUGUSTO"));
	}

	@Test
	void refusesAnEmptyValue() {
		assertThatThrownBy(() -> PayeeIdentifier.name(" * ")).isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> PayeeIdentifier.document("--")).isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> PayeeIdentifier.account(new CounterpartyAccount("33", "1", null)))
			.isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	void theReportedCounterpartyGivesDocumentThenAccountThenName() {
		ReportedCounterparty reported = new ReportedCounterparty("Beltrano Augusto", "123.456.789-01",
				PersonType.INDIVIDUAL, new CounterpartyAccount("260", "0001", "999"));

		assertThat(PayeeIdentifier.of(reported)).containsExactly(PayeeIdentifier.document("12345678901"),
				PayeeIdentifier.account(new CounterpartyAccount("260", "1", "999")),
				PayeeIdentifier.name("BELTRANO AUGUSTO"));
	}

	@Test
	void whatTheSourceDidNotInformIsLeftOut() {
		assertThat(PayeeIdentifier.of(new ReportedCounterparty("Primor", null, null, null)))
			.containsExactly(PayeeIdentifier.name("PRIMOR"));
		assertThat(PayeeIdentifier.of(new ReportedCounterparty(" ", "-", null, new CounterpartyAccount(null, null, null))))
			.isEmpty();
		assertThat(PayeeIdentifier.of(null)).isEmpty();
	}

	@Test
	void ofListsTheDocumentThenTheAccountThenTheNameAndSkipsWhatIsMissing() {
		ReportedCounterparty all = new ReportedCounterparty("Beltrano Augusto", "123.456.789-01", PersonType.INDIVIDUAL,
				new CounterpartyAccount("033", "0001", "12345-6"));

		assertThat(PayeeIdentifier.of(all)).extracting(PayeeIdentifier::kind)
			.containsExactly(Kind.DOCUMENT, Kind.ACCOUNT, Kind.NAME);
		assertThat(PayeeIdentifier.of(new ReportedCounterparty("Beltrano", null, null, null)))
			.extracting(PayeeIdentifier::kind)
			.containsExactly(Kind.NAME);
		assertThat(PayeeIdentifier.of(new ReportedCounterparty("Beltrano", "--", null,
				new CounterpartyAccount("33", "1", null)))).extracting(PayeeIdentifier::kind).containsExactly(Kind.NAME);
		assertThat(PayeeIdentifier.of(null)).isEmpty();
	}

	@Test
	void companyBaseIsTheFirstEightDigitsOfAFullCnpjOnly() {
		assertThat(PayeeIdentifier.document("12.345.678/0001-90").companyBase()).contains("12345678");
		assertThat(PayeeIdentifier.document("123.456.789-01").companyBase()).isEmpty();
		assertThat(PayeeIdentifier.document("***.456.789-**").companyBase()).isEmpty();
		assertThat(PayeeIdentifier.document("12345678*00190").companyBase()).isEmpty();
		assertThat(PayeeIdentifier.account(new CounterpartyAccount("033", "0001", "12345678000190")).companyBase())
			.isEmpty();
		assertThat(PayeeIdentifier.name("PRIMOR").companyBase()).isEmpty();
	}
}
