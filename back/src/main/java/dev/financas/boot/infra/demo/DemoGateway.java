package dev.financas.boot.infra.demo;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;

import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

import dev.financas.boot.application.demo.DemoSource;
import dev.financas.boot.domain.demo.DemoCatalog;
import dev.financas.boot.domain.demo.DemoLife;
import dev.financas.boot.domain.demo.DemoLife.Account;
import dev.financas.boot.domain.demo.DemoLife.AccountKind;
import dev.financas.boot.domain.demo.DemoLife.Fact;
import dev.financas.boot.domain.demo.DemoLife.Operation;
import dev.financas.boot.domain.demo.DemoLife.Party;
import dev.financas.sources.application.sync.SourceException;
import dev.financas.sources.application.sync.SourceGateway;
import dev.financas.sources.domain.connection.SourceItem;
import dev.financas.sources.domain.snapshot.SourceAccount;
import dev.financas.sources.domain.snapshot.SourceTransaction;
import dev.financas.sources.infra.pluggy.PluggyTranslator;

/**
 * A fonte da demonstração (ADR-0024, item 3): no lugar do Pluggy, que o perfil {@code demo} desliga. Entrega a
 * vida fictícia ({@link DemoLife}) no formato JSON do Pluggy e a traduz com o {@link PluggyTranslator} de
 * verdade: o "Como veio do banco" mostra um JSON crível, e o tradutor real é exercitado.
 *
 * Tem dois retratos. O da subida tem o que aconteceu até ontem e os pendentes de ontem e de hoje; depois que o
 * semeador chama {@link #advance()}, o próximo "Sincronizar agora" lê o segundo: chegam as transações de hoje e os
 * pendentes voltam efetivados com outro id. Ler de novo não muda mais nada.
 */
@Component
@Profile(DemoEnvironment.PROFILE)
public class DemoGateway implements SourceGateway, DemoSource {

	/** A única conexão que existe na demonstração. */
	public static final String ITEM_ID = DemoSource.ITEM_ID;

	/** A semente fixa: a mesma vida a cada subida (só o dia de hoje muda). */
	public static final long SEED = 7320L;

	private static final ZoneId ZONE = PluggyTranslator.ZONE;

	private final PluggyTranslator translator = new PluggyTranslator();

	private final JsonMapper json = JsonMapper.builder().build();

	private final DemoLife life;

	private final Clock clock;

	private final Instant firstUpdate;

	private volatile int snapshot = 1;

	private volatile Instant secondUpdate;

	public DemoGateway(Clock clock) {
		this.clock = clock;
		this.life = DemoLife.generate(SEED, LocalDate.now(clock.withZone(ZONE)));
		this.firstUpdate = clock.instant();
		this.secondUpdate = firstUpdate;
	}

	/** Passa para o segundo retrato: a próxima sincronização lê o dia de hoje. */
	@Override
	public void advance() {
		Instant now = clock.instant();
		secondUpdate = now.isAfter(firstUpdate) ? now : firstUpdate.plusSeconds(1);
		snapshot = 2;
	}

	@Override
	public DemoLife life() {
		return life;
	}

	@Override
	public boolean configured() {
		return true;
	}

	@Override
	public String credentialsLocation() {
		return "nenhum (demonstração)";
	}

	@Override
	public ZoneId zone() {
		return ZONE;
	}

	@Override
	public LocalDate historyStart() {
		return life.historyStart();
	}

	@Override
	public SourceItem item(String itemId) {
		requireItem(itemId);
		ObjectNode item = json.createObjectNode();
		item.put("id", ITEM_ID);
		item.put("status", "UPDATED");
		item.put("lastUpdatedAt", (snapshot == 1 ? firstUpdate : secondUpdate).toString());
		return translator.item(item);
	}

	@Override
	public List<Fetched<SourceAccount>> accounts(String itemId) {
		requireItem(itemId);
		return life.accounts().stream().map(this::accountJson).map(node -> fetched(node, translator.account(node))).toList();
	}

	@Override
	public List<Fetched<SourceTransaction>> transactions(String accountExternalId, LocalDate from) {
		if (!life.checking().id().equals(accountExternalId)) {
			return List.of();
		}
		return life.facts()
			.stream()
			.filter(fact -> fact.visibleIn(snapshot) && !fact.date().isBefore(from))
			.map(this::transactionJson)
			.map(node -> fetched(node, translator.transaction(node)))
			.toList();
	}

	private static void requireItem(String itemId) {
		if (!ITEM_ID.equals(itemId)) {
			throw new SourceException("Esta conexão não existe na demonstração");
		}
	}

	private <T> Fetched<T> fetched(JsonNode node, T translated) {
		String providerId = node.path("providerId").isString() ? node.path("providerId").asString() : null;
		return new Fetched<>(node.path("id").asString(), providerId, node.toString(), translated);
	}

	private ObjectNode accountJson(Account account) {
		ObjectNode node = json.createObjectNode();
		node.put("id", account.id());
		node.put("type", account.kind() == AccountKind.CREDIT_CARD ? "CREDIT" : "BANK");
		node.put("subtype", switch (account.kind()) {
			case CHECKING -> "CHECKING_ACCOUNT";
			case SAVINGS -> "SAVINGS_ACCOUNT";
			case CREDIT_CARD -> "CREDIT_CARD";
		});
		node.put("name", account.name());
		node.put("number", account.number());
		node.put("balance", life.balanceOf(account, snapshot));
		node.put("currencyCode", "BRL");
		node.put("itemId", ITEM_ID);
		node.put("owner", DemoCatalog.bankName(DemoCatalog.PERSON));
		return node;
	}

	private ObjectNode transactionJson(Fact fact) {
		boolean income = fact.amount().signum() > 0;
		ObjectNode node = json.createObjectNode();
		node.put("id", fact.idIn(snapshot));
		node.put("description", fact.description());
		node.put("descriptionRaw", fact.description());
		node.put("currencyCode", "BRL");
		node.put("amount", fact.amount());
		node.put("date", fact.date().atTime(12, 0).atZone(ZONE).toInstant().toString());
		node.put("accountId", fact.accountId());
		node.put("status", fact.pendingIn(snapshot) ? "PENDING" : "POSTED");
		node.putNull("providerId");
		node.put("type", income ? "CREDIT" : "DEBIT");
		node.put("operationType", operationType(fact.operation()));
		ObjectNode payment = node.putObject("paymentData");
		payment.put("paymentMethod", fact.operation() == Operation.PIX ? "PIX" : "OTHER");
		if (fact.note() != null) {
			payment.put("reason", fact.note());
		}
		Party party = fact.counterparty();
		if (party != null && fact.operation() == Operation.DEBIT) {
			ObjectNode merchant = node.putObject("merchant");
			merchant.put("businessName", party.name());
			merchant.put("cnpj", party.document());
		}
		else if (party != null) {
			partyJson(payment.putObject(income ? "payer" : "receiver"), party);
			partyJson(payment.putObject(income ? "receiver" : "payer"), DemoCatalog.holder());
		}
		return node;
	}

	private static void partyJson(ObjectNode side, Party party) {
		side.put("name", party.name());
		ObjectNode document = side.putObject("documentNumber");
		document.put("type", party.type().name());
		document.put("value", party.document());
	}

	private static String operationType(Operation operation) {
		return switch (operation) {
			case PIX -> "PIX";
			case SALARY -> "PORTABILIDADE_SALARIO";
			case BILL -> "CONVENIO_ARRECADACAO";
			case DEBIT -> "CARTAO";
			case YIELD -> "RENDIMENTO_APLIC_FINANCEIRA";
		};
	}
}
