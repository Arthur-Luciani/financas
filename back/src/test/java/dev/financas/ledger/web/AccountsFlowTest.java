package dev.financas.ledger.web;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import tools.jackson.databind.JsonNode;

import dev.financas.boot.support.Api.Response;
import dev.financas.history.application.ChangeRecorder;
import dev.financas.history.domain.ChangeCause;
import dev.financas.ledger.application.account.AccountRepository;
import dev.financas.ledger.domain.account.Account;
import dev.financas.ledger.domain.account.AccountClass;

/** Contas e categorias pela API: arquivar, nomes únicos, reordenar, desfazer e o formato de erro. */
class AccountsFlowTest extends LedgerFlowTest {

	@Autowired
	private ChangeRecorder recorder;

	@Autowired
	private AccountRepository accounts;

	@Test
	void archivingACategoryWithTransactionsKeepsThemVisibleAndTakesItOutOfTheOptions() {
		long santander = checking("Santander");
		long leisure = category("Lazer");
		long football = subcategory(leisure, "Futebol");
		long id = record(santander, "-55.00", "2026-08-09").get("transaction").get("id").asLong();
		classify(id, football).ok();

		api().patch(Map.of("archived", true), "/api/accounts/{id}", leisure).ok();

		assertThat(names(api().get("/api/accounts?klass=EXPENSE").ok())).doesNotContain("Lazer", "Futebol");
		assertThat(list(api().get("/api/accounts?klass=EXPENSE&includeArchived=true").ok()))
			.filteredOn(account -> account.get("archived").asBoolean())
			.extracting(account -> account.get("name").asString())
			.containsExactlyInAnyOrder("Lazer", "Futebol");
		assertThat(counterAccounts(transaction(id))).containsExactly(football);
		assertThat(transactions("2026-08-01", "2026-08-31", football)).hasSize(1);
		assertThat(balance(football, "2026-08-31", "POSTED")).isEqualByComparingTo("55.00");

		long other = record(santander, "-20.00", "2026-08-10").get("transaction").get("id").asLong();
		Response archived = classify(other, football);
		assertThat(archived.status()).isEqualTo(409);
		assertThat(archived.body().get("message").asString()).isEqualTo("\"Futebol\" está arquivada");

		Response child = api().patch(Map.of("archived", false), "/api/accounts/{id}", football);
		assertThat(child.status()).isEqualTo(409);
		assertThat(child.body().get("message").asString()).isEqualTo("Restaure \"Lazer\" antes de \"Futebol\"");
	}

	@Test
	void namesAreUniqueAmongAllAccountsIgnoringCase() {
		category("Mercado");

		Response category = api().post(Map.of("name", " mercado ", "type", "CATEGORY", "klass", "EXPENSE"),
				"/api/accounts");
		Response account = api().post(Map.of("name", "MERCADO", "type", "CHECKING"), "/api/accounts");

		assertThat(category.status()).isEqualTo(409);
		assertThat(category.body().get("code").asString()).isEqualTo("CONFLICT");
		assertThat(category.body().get("message").asString()).isEqualTo("Já existe uma categoria chamada \"Mercado\"");
		assertThat(account.status()).isEqualTo(409);
	}

	@Test
	void renamingAndReorderingAreUndone() {
		long food = category("Alimentação");
		long health = category("Saúde");
		long rename = api().patch(Map.of("name", "Comida"), "/api/accounts/{id}", food).ok().get("changeSetId").asLong();
		long move = api().post(Map.of("direction", "UP"), "/api/accounts/{id}/move", health).ok().get("changeSetId")
			.asLong();

		assertThat(names(api().get("/api/accounts?klass=EXPENSE").ok())).containsSubsequence("Saúde", "Comida");

		undo(move).ok();
		undo(rename).ok();

		assertThat(names(api().get("/api/accounts?klass=EXPENSE").ok())).containsSubsequence("Alimentação", "Saúde");
	}

	@Test
	void undoingAndRedoingGivesTheOldNameBackWhenACategoryCreatedInTheSameChangeTookIt() {
		long x = category("Hortifruti");
		Long changeSetId = recorder.recorded(ChangeCause.ACCOUNTS, () -> {
			accounts.save(accounts.findExisting(x).rename("Sacolão"));
			return accounts.save(Account.category("Hortifruti", AccountClass.EXPENSE, 99));
		}).changeSetId();
		List<String> after = names(api().get("/api/accounts?klass=EXPENSE").ok());
		assertThat(after).contains("Sacolão", "Hortifruti");

		long undo = undo(changeSetId).ok().get("changeSetId").asLong();

		assertThat(names(api().get("/api/accounts?klass=EXPENSE").ok())).contains("Hortifruti").doesNotContain("Sacolão");
		assertThat(accounts.findExisting(x).name()).isEqualTo("Hortifruti");

		undo(undo).ok();

		assertThat(names(api().get("/api/accounts?klass=EXPENSE").ok())).contains("Sacolão", "Hortifruti");
		assertThat(accounts.findExisting(x).name()).isEqualTo("Sacolão");
	}

	@Test
	void undoingStillRefusesANameTakenByAnAccountThatStays() {
		long x = category("Papelaria");
		Long rename = api().patch(Map.of("name", "Cartório"), "/api/accounts/{id}", x).ok().get("changeSetId").asLong();
		long other = category("Papelaria");

		Response undo = undo(rename);

		assertThat(undo.status()).isEqualTo(409);
		assertThat(accounts.findExisting(x).name()).isEqualTo("Cartório");
		assertThat(accounts.findExisting(other).name()).isEqualTo("Papelaria");
	}

	@Test
	void undoingTheCreationOfACategoryThatWasUsedIsRefused() {
		long inter = checking("Inter");
		JsonNode created = api().post(Map.of("name", "Pets", "type", "CATEGORY", "klass", "EXPENSE"), "/api/accounts")
			.ok();
		long pets = created.get("account").get("id").asLong();
		long id = record(inter, "-80.00", "2026-08-11").get("transaction").get("id").asLong();
		classify(id, pets).ok();

		Response undo = undo(created.get("changeSetId").asLong());

		assertThat(undo.status()).isEqualTo(409);
		assertThat(undo.body().get("message").asString()).isEqualTo("\"Pets\" já tem lançamentos e não pode ser apagada");
		assertThat(names(api().get("/api/accounts?klass=EXPENSE").ok())).contains("Pets");
	}

	@Test
	void closingAnAccountRefusesLaterEntries() {
		long old = checking("Conta antiga");
		record(old, "-10.00", "2026-08-20");

		Response early = api().post(Map.of("on", "2026-08-19"), "/api/accounts/{id}/close", old);
		assertThat(early.status()).isEqualTo(409);
		assertThat(early.body().get("message").asString())
			.isEqualTo("\"Conta antiga\" tem lançamentos depois de 19/08/2026");

		api().post(Map.of("on", "2026-08-31"), "/api/accounts/{id}/close", old).ok();
		Response late = api().post(Map.of("accountId", old, "amount", "-1.00", "postedOn", "2026-09-01"),
				"/api/transactions");
		assertThat(late.status()).isEqualTo(400);
		assertThat(late.body().get("message").asString()).isEqualTo("A conta \"Conta antiga\" foi encerrada em 31/08/2026");
	}

	@Test
	void errorsComeInOneFormat() {
		long market = category("Feira");

		Response notFound = api().get("/api/transactions/{id}", 999_999);
		Response missing = api().post(Map.of(), "/api/transactions");
		Response unreadable = api().post(Map.of("accountId", market, "amount", "abc", "postedOn", "2026-08-01"),
				"/api/transactions");
		Response onACategory = api().post(Map.of("accountId", market, "amount", "-1.00", "postedOn", "2026-08-01"),
				"/api/transactions");

		assertThat(notFound.status()).isEqualTo(404);
		assertThat(notFound.body().get("code").asString()).isEqualTo("NOT_FOUND");
		assertThat(notFound.body().get("message").asString()).isEqualTo("A transação 999999 não existe");
		assertThat(missing.status()).isEqualTo(400);
		assertThat(missing.body().get("message").asString()).isEqualTo("Informe a conta");
		assertThat(unreadable.status()).isEqualTo(400);
		assertThat(unreadable.body().get("code").asString()).isEqualTo("INVALID");
		assertThat(onACategory.status()).isEqualTo(400);
		assertThat(onACategory.body().get("message").asString()).isEqualTo("Lançamento de fato só numa conta acompanhada");

		Response noRoute = api().get("/api/nada-aqui");
		Response wrongMethod = api().patch(Map.of(), "/api/history");
		assertThat(noRoute.status()).isEqualTo(404);
		assertThat(noRoute.body().get("code").asString()).isEqualTo("NOT_FOUND");
		assertThat(wrongMethod.status()).isEqualTo(405);
		assertThat(wrongMethod.body().get("code").asString()).isEqualTo("INVALID");
	}

	private static List<String> names(JsonNode accounts) {
		return list(accounts).stream().map(account -> account.get("name").asString()).toList();
	}
}
