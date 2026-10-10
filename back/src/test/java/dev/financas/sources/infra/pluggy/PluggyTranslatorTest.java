package dev.financas.sources.infra.pluggy;

import static dev.financas.sources.infra.pluggy.PluggyFixtures.CHECKING_ID;
import static dev.financas.sources.infra.pluggy.PluggyFixtures.item;
import static dev.financas.sources.infra.pluggy.PluggyFixtures.transaction;
import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import tools.jackson.databind.node.ObjectNode;

import dev.financas.ledger.domain.transaction.Channel;
import dev.financas.ledger.domain.transaction.CounterpartyAccount;
import dev.financas.ledger.domain.transaction.EntryStatus;
import dev.financas.ledger.domain.transaction.PersonType;
import dev.financas.ledger.domain.transaction.ReportedCounterparty;
import dev.financas.sources.domain.connection.ConnectionStatus;
import dev.financas.sources.domain.connection.SourceItem;
import dev.financas.sources.domain.snapshot.AccountKind;
import dev.financas.sources.domain.snapshot.SourceAccount;
import dev.financas.sources.domain.snapshot.SourceTransaction;

class PluggyTranslatorTest {

	private final PluggyTranslator translator = new PluggyTranslator();

	// item

	@Test
	void anUpdatedItemIsOkWithTheLastUpdate() {
		SourceItem item = translator.item(item());

		assertThat(item).isEqualTo(new SourceItem(ConnectionStatus.OK, null, Instant.parse("2026-10-10T01:35:28.280Z")));
	}

	@ParameterizedTest
	@CsvSource({ "UPDATING, UPDATING", "LOGIN_ERROR, LOGIN_ERROR", "WAITING_USER_INPUT, LOGIN_ERROR",
			"OUTDATED, OUTDATED", "SOMETHING_NEW, OUTDATED" })
	void theStatusOfTheItemIsTranslated(String pluggy, ConnectionStatus expected) {
		ObjectNode item = item();
		item.put("status", pluggy);

		assertThat(translator.item(item).status()).isEqualTo(expected);
	}

	@Test
	void aLoginErrorTellsWhatToDo() {
		SourceItem item = translator.item(PluggyFixtures.read("item-login-error.json"));

		assertThat(item.status()).isEqualTo(ConnectionStatus.LOGIN_ERROR);
		assertThat(item.detail()).contains("Meu Pluggy");
	}

	// contas

	@Test
	void theCheckingAccountKeepsNameNumberAndBalance() {
		SourceAccount account = translator.account(PluggyFixtures.accounts().get(0));

		assertThat(account).isEqualTo(new SourceAccount(CHECKING_ID, AccountKind.CHECKING, "Banco Santander", null,
				"01000123456-7", new BigDecimal("5234.56")));
	}

	@ParameterizedTest
	@CsvSource({ "BANK, CHECKING_ACCOUNT, CHECKING", "BANK, SAVINGS_ACCOUNT, SAVINGS", "CREDIT, CREDIT_CARD, CREDIT_CARD",
			"INVESTMENT, MUTUAL_FUNDS, OTHER" })
	void theKindOfTheAccountIsTranslated(String type, String subtype, AccountKind expected) {
		ObjectNode account = PluggyFixtures.accounts().get(0);
		account.put("type", type).put("subtype", subtype);

		assertThat(translator.account(account).kind()).isEqualTo(expected);
	}

	@Test
	void theCreditCardIsTranslatedButNotTracked() {
		SourceAccount card = translator.account(PluggyFixtures.accounts().get(1));

		assertThat(card.kind()).isEqualTo(AccountKind.CREDIT_CARD);
	}

	// transações

	@Test
	void aPixSentToACompanyTakesTheReceiver() {
		SourceTransaction tx = translator.transaction(transaction(6));

		assertThat(tx.externalId()).isEqualTo("7e000000-0000-4000-8000-000000000006");
		assertThat(tx.accountExternalId()).isEqualTo(CHECKING_ID);
		assertThat(tx.amount()).isEqualByComparingTo("-30.97");
		assertThat(tx.date()).isEqualTo(LocalDate.of(2026, 9, 15));
		assertThat(tx.status()).isEqualTo(EntryStatus.POSTED);
		assertThat(tx.channel()).isEqualTo(Channel.PIX);
		assertThat(tx.description()).isEqualTo("PIX ENVIADO Transporte Exemplo");
		assertThat(tx.counterparty()).isEqualTo(new ReportedCounterparty("TRANSPORTE EXEMPLO TECNOLOGIA LTDA",
				"22333444000105", PersonType.COMPANY, new CounterpartyAccount(null, "0001", "00000000000000098765-4")));
	}

	@Test
	void withoutTheNameInThePaymentTheNameComesFromTheDescription() {
		SourceTransaction tx = translator.transaction(transaction(5));

		assertThat(tx.counterparty()).isEqualTo(new ReportedCounterparty("Joao da Silva Exemplo", "11122233396",
				PersonType.INDIVIDUAL, new CounterpartyAccount("260", "0001", "000012345678-9")));
	}

	@Test
	void anIncomingPixTakesThePayer() {
		SourceTransaction tx = translator.transaction(transaction(7));

		assertThat(tx.amount()).isEqualByComparingTo("38.00");
		assertThat(tx.counterparty().name()).isEqualTo("Maria Souza Exemplo");
		assertThat(tx.counterparty().document()).isEqualTo("22233344405");
		assertThat(tx.counterparty().personType()).isEqualTo(PersonType.INDIVIDUAL);
	}

	@Test
	void theDateIsTheDayInSaoPaulo() {
		assertThat(translator.transaction(transaction(7)).date()).as("02:27 UTC é 23:27 da véspera")
			.isEqualTo(LocalDate.of(2026, 9, 30));
	}

	@Test
	void aReturnedPixIsAReversal() {
		SourceTransaction tx = translator.transaction(transaction(9));

		assertThat(tx.channel()).isEqualTo(Channel.REVERSAL);
		assertThat(tx.counterparty().document()).isEqualTo("33444555000191");
	}

	@ParameterizedTest
	@CsvSource({ "DEVOLUÇÃO PIX   Fulano", "Devolução de compra   Loja", "ESTORNO   Loja" })
	void aReversalIsRecognizedWithOrWithoutAccents(String description) {
		ObjectNode tx = transaction(9);
		tx.put("description", description);

		assertThat(translator.transaction(tx).channel()).isEqualTo(Channel.REVERSAL);
	}

	@Test
	void aDebitCardPurchaseTakesTheNameWithoutThePurchaseDate() {
		SourceTransaction tx = translator.transaction(transaction(3));

		assertThat(tx.channel()).isEqualTo(Channel.DEBIT);
		assertThat(tx.counterparty()).isEqualTo(new ReportedCounterparty("MERCADO BOM PRECO", null, null, null));
	}

	@Test
	void theMerchantIsTheCounterpartyWhenThePaymentHasNone() {
		SourceTransaction tx = translator.transaction(transaction(4));

		assertThat(tx.counterparty())
			.isEqualTo(new ReportedCounterparty("PADARIA PAO DOURADO LTDA", "11222333000181", PersonType.COMPANY, null));
	}

	@Test
	void theYieldHasNoCounterparty() {
		SourceTransaction tx = translator.transaction(transaction(1));

		assertThat(tx.channel()).isEqualTo(Channel.YIELD);
		assertThat(tx.counterparty()).isNull();
		assertThat(tx.amount()).isEqualByComparingTo("0.05");
	}

	@Test
	void theSalaryByPortabilityIsATedFromTheEmployer() {
		SourceTransaction tx = translator.transaction(transaction(2));

		assertThat(tx.channel()).isEqualTo(Channel.TED);
		assertThat(tx.counterparty()).isEqualTo(new ReportedCounterparty("EMPRESA EXEMPLO LTDA", null, null, null));
	}

	@Test
	void aBillPaymentIsABoleto() {
		assertThat(translator.transaction(transaction(10)).channel()).isEqualTo(Channel.BOLETO);
	}

	@Test
	void aPendingTransactionStaysPending() {
		assertThat(translator.transaction(transaction(11)).status()).isEqualTo(EntryStatus.PENDING);
	}

	@ParameterizedTest
	@CsvSource({ "TED, OTHER, TED", "DOC, OTHER, TED", "TRANSFERENCIA_MESMA_INSTITUICAO, OTHER, TED",
			"BOLETO, BOLETO, BOLETO", "TARIFA_SERVICOS_AVULSOS, OTHER, FEE", "ENCARGOS_JUROS, OTHER, FEE",
			"SAQUE, OTHER, WITHDRAWAL", "DEPOSITO, OTHER, DEPOSIT", "ESTORNO, OTHER, REVERSAL",
			"FOLHA_PAGAMENTO, OTHER, TED", "ALGO_NOVO, PIX, PIX", "ALGO_NOVO, TED, TED", "ALGO_NOVO, OTHER, OTHER" })
	void theChannelComesFromTheOperationTypeThenFromThePaymentMethod(String operationType, String method,
			Channel expected) {
		ObjectNode tx = transaction(10);
		tx.put("operationType", operationType);
		((ObjectNode) tx.path("paymentData")).put("paymentMethod", method);
		tx.put("description", "OPERACAO QUALQUER");

		assertThat(translator.transaction(tx).channel()).isEqualTo(expected);
	}

	@Test
	void withoutOperationTypeThePaymentMethodDecides() {
		ObjectNode tx = transaction(5);
		tx.putNull("operationType");

		assertThat(translator.transaction(tx).channel()).isEqualTo(Channel.PIX);
	}

	@Test
	void thePixMessageIsTheSuggestedNote() {
		ObjectNode tx = transaction(5);
		((ObjectNode) tx.path("paymentData")).put("reason", "  rachar a pizza ");

		assertThat(translator.transaction(tx).suggestedNote()).isEqualTo("rachar a pizza");
	}

	@Test
	void theProviderIdIsKeptWhenItComes() {
		ObjectNode tx = transaction(5);
		tx.put("providerId", "prov-123");

		assertThat(translator.transaction(tx).providerId()).isEqualTo("prov-123");
	}

	@Test
	void aTransactionOfZeroIsNotTranslated() {
		ObjectNode tx = transaction(5);
		tx.put("amount", 0);

		assertThat(translator.transaction(tx)).isNull();
	}

	@Test
	void withoutPaymentDataNorMerchantTheDescriptionNamesTheCounterparty() {
		ObjectNode tx = transaction(5);
		tx.putNull("paymentData");

		assertThat(tx.path("paymentData").isNull()).isTrue();
		assertThat(translator.transaction(tx).counterparty())
			.isEqualTo(new ReportedCounterparty("Joao da Silva Exemplo", null, null, null));
		assertThat(translator.transaction(tx).channel()).isEqualTo(Channel.PIX);
	}
}
