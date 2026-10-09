package dev.financas.boot.support;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.annotation.DirtiesContext.ClassMode;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.web.client.RestClient;

import dev.financas.boot.CofreApplication;

/**
 * Base dos testes de fluxo (ADR-0015, item 3): sobe o {@link CofreApplication} numa porta
 * aleatória, com a configuração própria do app novo, apontando para uma cópia do
 * {@link TemplateDatabase banco-modelo}.
 *
 * Cada classe de teste tem o seu contexto e a sua cópia ({@code AFTER_CLASS}): um fluxo de
 * usuário por classe, com os métodos da classe vendo o que os anteriores gravaram.
 *
 * Depois de cada teste, o banco é varrido: nenhuma transação pode ter lançamentos que não somam
 * zero (ADR-0014; a soma zero é do domínio, e esta é a conferência de que nenhum caminho a furou).
 */
@SpringBootTest(classes = CofreApplication.class, webEnvironment = WebEnvironment.RANDOM_PORT,
		properties = CofreApplication.CONFIG)
@DirtiesContext(classMode = ClassMode.AFTER_CLASS)
public abstract class FlowTest {

	@TempDir
	static Path dataDir;

	@LocalServerPort
	private int port;

	@Autowired
	private JdbcClient jdbc;

	@DynamicPropertySource
	static void copyOfTheTemplate(DynamicPropertyRegistry registry) {
		// chamado uma vez por contexto: a cópia é feita aqui, não no fornecedor do valor
		Path db = TemplateDatabase.copyTo(dataDir);
		registry.add("cofre.data.db-path", db::toString);
	}

	@AfterEach
	void everyTransactionInTheDatabaseSumsToZero() {
		List<Map<String, Object>> rows = jdbc.sql("SELECT transaction_id, amount FROM entry").query().listOfRows();
		Map<Object, BigDecimal> sums = rows.stream()
			.collect(Collectors.groupingBy(row -> row.get("transaction_id"),
					Collectors.reducing(BigDecimal.ZERO, row -> new BigDecimal((String) row.get("amount")),
							BigDecimal::add)));
		assertThat(sums).as("transações que não somam zero").allSatisfy((tx, sum) -> assertThat(sum).isZero());
	}

	/** O arquivo do banco desta classe de teste. */
	protected static Path databaseFile() {
		return dataDir.resolve("cofre.db");
	}

	/** A API do app novo, sem lançar exceção nas respostas de erro (para conferi-las). */
	protected Api api() {
		return new Api(client());
	}

	/** Cliente com o HttpClient do JDK, que suporta PATCH (o HttpURLConnection não). */
	protected RestClient client() {
		return RestClient.builder()
			.baseUrl("http://localhost:" + port)
			.requestFactory(new JdkClientHttpRequestFactory())
			.build();
	}
}
