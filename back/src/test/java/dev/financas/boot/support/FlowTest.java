package dev.financas.boot.support;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.annotation.DirtiesContext.ClassMode;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.web.client.RestClient;

import dev.financas.boot.CofreApplication;
import dev.financas.boot.support.sensors.Finding;
import dev.financas.boot.support.sensors.QueryPlanSensor;
import dev.financas.boot.support.sensors.RepeatedStatementSensor;
import dev.financas.boot.support.sensors.SensorMode;
import dev.financas.boot.support.sensors.SensorReport;
import dev.financas.boot.support.sensors.SensorsConfig;
import dev.financas.boot.support.sensors.WorkUnit;

/**
 * Base dos testes de fluxo (ADR-0015, item 3): sobe o {@link CofreApplication} numa porta
 * aleatória, com a configuração do Cofre ({@code cofre.yml}), apontando para uma cópia do
 * {@link TemplateDatabase banco-modelo}.
 *
 * Cada classe de teste tem o seu contexto e a sua cópia ({@code AFTER_CLASS}): um fluxo de
 * usuário por classe, com os métodos da classe vendo o que os anteriores gravaram.
 *
 * Depois de cada teste, o banco é varrido: nenhuma transação pode ter lançamentos que não somam
 * zero (ADR-0014; a soma zero é do domínio, e esta é a conferência de que nenhum caminho a furou). E os sensores do
 * banco (ADR-0052) recebem as unidades de trabalho do teste: cada requisição e cada execução nos executores dos
 * eventos, com os comandos JDBC que ela fez ({@link SensorsConfig}).
 */
@SpringBootTest(classes = CofreApplication.class, webEnvironment = WebEnvironment.RANDOM_PORT,
		properties = { CofreApplication.CONFIG, FlowTest.PLUGGY_ENABLED, FlowTest.NO_SYNC, FlowTest.NO_CREDENTIALS_FILE,
				FlowTest.NO_CLIENT_ID, FlowTest.NO_CLIENT_SECRET, FlowTest.NO_PLUGGY, FlowTest.NO_DAILY_BACKUP, FlowTest.NO_UPDATE,
				FlowTest.NO_UPDATE_TOKEN, FlowTest.NO_UPDATE_TASK, FlowTest.NO_UPDATE_STATE, FlowTest.NO_GITHUB, FlowTest.NO_CNPJ, FlowTest.NO_BRASILAPI, FlowTest.NO_EMAIL, FlowTest.NO_OLLAMA })
@DirtiesContext(classMode = ClassMode.AFTER_CLASS)
@Import(SensorsConfig.class)
public abstract class FlowTest {

	/** A fonte Pluggy existe (o padrão), mas nunca de verdade: veja abaixo. */
	public static final String PLUGGY_ENABLED = "cofre.pluggy.enabled=true";

	/*
	 * Nenhum teste fala com o Pluggy de verdade nem lê as credenciais da máquina (o
	 * ~/.financas/pluggy.properties e as variáveis de ambiente): sem agendador, sem credencial e com
	 * a URL num endereço fechado. Os testes das Fontes apontam para o Pluggy falso.
	 */
	public static final String NO_SYNC = "cofre.pluggy.sync.enabled=false";

	public static final String NO_CREDENTIALS_FILE = "cofre.pluggy.credentials-file="
			+ "target/sem-credenciais-pluggy.properties";

	public static final String NO_CLIENT_ID = "cofre.pluggy.client-id=";

	public static final String NO_CLIENT_SECRET = "cofre.pluggy.client-secret=";

	public static final String NO_PLUGGY = "cofre.pluggy.base-url=http://127.0.0.1:9";

	/** Sem o backup diário do serviço (já é o padrão; explícito, como o resto do que roda sozinho). */
	public static final String NO_DAILY_BACKUP = "cofre.backup.daily.enabled=false";

	/*
	 * Nem o GitHub de verdade nem o token da máquina (~/.financas/atualizacao.properties): a
	 * atualização pelo app desligada, sem tarefa e com a API num endereço fechado. Os testes da
	 * atualização apontam para o GitHub falso.
	 */
	public static final String NO_UPDATE = "cofre.update.enabled=false";

	public static final String NO_UPDATE_TOKEN = "cofre.update.token-file=target/sem-token-github.properties";

	public static final String NO_UPDATE_TASK = "cofre.update.task=";

	/** Nem o pedido e o resultado da máquina (~/.financas/atualizacao). */
	public static final String NO_UPDATE_STATE = "cofre.update.state-dir=target/sem-estado-atualizacao";

	public static final String NO_GITHUB = "cofre.update.api-base-url=http://127.0.0.1:9";

	/** Nem a BrasilAPI de verdade: sem o agendador da consulta de CNPJ e com a URL num endereço fechado (ADR-0041). */
	public static final String NO_CNPJ = "cofre.cnpj.enabled=false";

	/** Sem o trabalhador dos pedidos do email: teste nenhum chama o Gmail (ADR-0042). */
	public static final String NO_EMAIL = "cofre.email.enabled=false";

	/** Nem o Ollama de verdade: o endereço padrão fecha numa porta sem ninguém; os fluxos usam o FakeOllama (ADR-0044). */
	public static final String NO_OLLAMA = "cofre.email.ollama-default=http://127.0.0.1:9";

	public static final String NO_BRASILAPI = "cofre.cnpj.base-url=http://127.0.0.1:9";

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

	/**
	 * Os sensores do banco olham as unidades de trabalho que terminaram (ADR-0052): os achados vão para o relatório e,
	 * no modo falha, reprovam o teste que os causou. Uma execução em segundo plano que termina depois do teste entra no
	 * seguinte.
	 */
	@AfterEach
	void theDatabaseSensorsSeeTheWorkUnits() {
		SensorsConfig.awaitRequests(Duration.ofSeconds(5));
		List<WorkUnit> units = WorkUnit.drainFinished();
		List<Finding> repeated = units.stream()
			.flatMap(unit -> RepeatedStatementSensor.findings(unit).stream())
			.toList();
		List<Finding> plans = units.stream()
			.flatMap(unit -> QueryPlanSensor.instance().findings(unit).stream())
			.toList();
		SensorReport.instance().report(RepeatedStatementSensor.NAME, repeated);
		SensorReport.instance().report(QueryPlanSensor.NAME, plans);
		SensorReport.failIfNeeded(SensorMode.CURRENT, Stream.concat(repeated.stream(), plans.stream()).toList());
	}

	/** O arquivo do banco desta classe de teste. */
	protected static Path databaseFile() {
		return dataDir.resolve("cofre.db");
	}

	/** A porta em que o Cofre deste teste escuta. */
	protected int port() {
		return port;
	}

	/** A API do Cofre, sem lançar exceção nas respostas de erro (para conferi-las). */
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
