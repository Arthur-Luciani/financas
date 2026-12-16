package dev.financas.classification.web;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;

import tools.jackson.databind.JsonNode;

import dev.financas.boot.support.StoredIdentities;
import dev.financas.classification.application.Reclassifier;
import dev.financas.classification.application.company.CompanyEntryRepository;
import dev.financas.classification.application.payee.PayeeRepository;
import dev.financas.classification.domain.company.Company;
import dev.financas.classification.domain.company.CompanyEntry;
import dev.financas.ledger.application.transaction.TransactionRepository;

/**
 * A identidade da contraparte na resolução gravada (#574, etapa 1; ADR-0055): depois de cada caminho que muda quem
 * está do outro lado (cadastrar, juntar, separar, apagar, a consulta do CNPJ e a subida), o favorecido ou a chave do
 * nome sem cadastro gravados são os que o classificador dá. A sincronização está no {@code SyncIdentityFlowTest}.
 */
class CounterpartyIdentityFlowTest extends ClassificationFlowTest {

	@Autowired
	JdbcClient jdbc;

	@Autowired
	TransactionRepository transactions;

	@Autowired
	PayeeRepository payees;

	@Autowired
	CompanyEntryRepository companies;

	@Autowired
	Reclassifier reclassifier;

	private void identitiesMatch() {
		StoredIdentities.matchTheClassifier(jdbc, transactions, payees);
	}

	private String storedKey(JsonNode tx) {
		return jdbc.sql("SELECT counterparty_key FROM transaction_resolution WHERE transaction_id = :id")
			.param("id", tx.get("id").asLong())
			.query(String.class)
			.optional()
			.orElse(null);
	}

	private Long storedPayee(JsonNode tx) {
		return jdbc.sql("SELECT payee_id FROM transaction_resolution WHERE transaction_id = :id")
			.param("id", tx.get("id").asLong())
			.query(Long.class)
			.optional()
			.orElse(null);
	}

	private JsonNode createPayee(JsonNode tx) {
		return api().post(Map.of("transactionId", tx.get("id").asLong()), "/api/payees").ok();
	}

	@Test
	void theStoredIdentityFollowsEveryPathThatChangesWhoIsOnTheOtherSide() {
		long checking = checking("Conta Identidade");
		JsonNode full = pix(checking, "-10.00", "2026-08-02", "Rosana Aparecida Dias Lima");
		JsonNode cut = pix(checking, "-20.00", "2026-08-03", "ROSANA APARECIDA DIAS LIM");
		JsonNode padaria = record(checking, "-7.00", "2026-08-04", "PIX", "PIX ENVIADO",
				Map.of("name", "Padaria do Zé*", "document", "11222333000181", "personType", "COMPANY"));
		JsonNode loose = pix(checking, "-5.00", "2026-08-05", "Sem Cadastro Ltda");
		identitiesMatch();
		assertThat(storedKey(padaria)).isEqualTo("PADARIA DO ZE");
		assertThat(storedPayee(loose)).isNull();
		assertThat(storedKey(loose)).isEqualTo("SEM CADASTRO LTDA");

		// cadastrar: a identidade vira o favorecido, e a chave do nome informado fica
		long rosana = createPayee(full).get("payee").get("id").asLong();
		long other = createPayee(cut).get("payee").get("id").asLong();
		identitiesMatch();
		assertThat(storedPayee(full)).isEqualTo(rosana);
		assertThat(storedKey(full)).isEqualTo("ROSANA APARECIDA DIAS LIMA");

		// juntar: o nome cortado passa a ser da Rosana
		api().post(Map.of("otherId", other), "/api/payees/{id}/merge", rosana).ok();
		identitiesMatch();
		assertThat(storedPayee(cut)).isEqualTo(rosana);

		// separar: o nome cortado sai da Rosana e fica sem cadastro
		api().post(Map.of("kind", "NAME", "value", "ROSANA APARECIDA DIAS LIM"), "/api/payees/{id}/separate", rosana).ok();
		identitiesMatch();
		assertThat(storedPayee(cut)).isNull();
		assertThat(storedKey(cut)).isEqualTo("ROSANA APARECIDA DIAS LIM");

		// apagar (o desfazer do cadastro): sem favorecido, a identidade volta a ser a chave
		JsonNode created = createPayee(padaria);
		assertThat(storedPayee(padaria)).isEqualTo(created.get("payee").get("id").asLong());
		undo(created.get("changeSetId").asLong()).ok();
		identitiesMatch();
		assertThat(storedPayee(padaria)).isNull();
		assertThat(storedKey(padaria)).isEqualTo("PADARIA DO ZE");

		// a consulta do CNPJ: o nome mostrado muda, a identidade não
		createPayee(padaria);
		companies.save(CompanyEntry.found(new Company("11222333000181", "PADARIA DO ZÉ", "ZE COMERCIO LTDA", "5611203"),
				Instant.parse("2026-10-31T12:00:00Z")));
		reclassifier.refreshResolutionsOfCnpj("11222333000181");
		identitiesMatch();

		// a subida: a resolução sem a chave (a de antes da V26) ganha a chave
		jdbc.sql("UPDATE transaction_resolution SET counterparty_key = NULL").update();
		reclassifier.refreshResolutions(null);
		identitiesMatch();
		assertThat(storedKey(loose)).isEqualTo("SEM CADASTRO LTDA");
	}
}
