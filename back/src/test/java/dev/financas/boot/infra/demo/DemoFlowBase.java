package dev.financas.boot.infra.demo;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.StreamSupport;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.MethodOrderer.OrderAnnotation;
import org.junit.jupiter.api.TestMethodOrder;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.annotation.DirtiesContext.ClassMode;
import org.springframework.web.client.RestClient;

import tools.jackson.databind.JsonNode;

import dev.financas.boot.CofreApplication;

/**
 * Base dos fluxos da demonstração semeada (ADR-0024, item 3): o perfil {@code demo} sobe com "hoje" em 19/10/2026
 * (outra data pelo {@code demo.teste.agora}),
 * a fonte de demonstração entrega a vida fictícia, e tudo passa pela sincronização, pela classificação e pelo
 * histórico de verdade. Cada classe tem o seu contexto e o seu banco; os métodos andam em ordem, e o que um grava
 * (a sincronização, o desfazer) o seguinte vê.
 */
@SpringBootTest(classes = CofreApplication.class, webEnvironment = WebEnvironment.RANDOM_PORT,
		properties = { CofreApplication.CONFIG, "spring.profiles.active=demo", "cofre.demo.dir=target/demo-flow-test" })
@DirtiesContext(classMode = ClassMode.AFTER_CLASS)
@Import(DemoFlowBase.FixedClock.class)
@TestMethodOrder(OrderAnnotation.class)
abstract class DemoFlowBase {

	@TestConfiguration
	static class FixedClock {

		/** "Hoje" da demonstração: 19/10/2026, ou o {@code demo.teste.agora} da classe ({@code @TestPropertySource}). */
		@Bean
		@Primary
		Clock fixedClock(@Value("${demo.teste.agora:2026-10-19T15:00:00Z}") Instant now) {
			return Clock.fixed(now, ZoneId.of("America/Sao_Paulo"));
		}
	}

	static final List<String> CLOSED_MONTHS = List.of("2026-04", "2026-05", "2026-06", "2026-07", "2026-08",
			"2026-09");

	@LocalServerPort
	private int port;

	@Autowired
	private JdbcClient jdbc;

	@AfterEach
	void everyTransactionSumsToZero() {
		Map<Object, BigDecimal> sums = jdbc.sql("SELECT transaction_id, amount FROM entry")
			.query()
			.listOfRows()
			.stream()
			.collect(Collectors.groupingBy(row -> row.get("transaction_id"),
					Collectors.reducing(BigDecimal.ZERO, row -> new BigDecimal((String) row.get("amount")),
							BigDecimal::add)));
		assertThat(sums).as("transações que não somam zero").allSatisfy((tx, sum) -> assertThat(sum).isZero());
	}

	JsonNode changeSetOf(String cause) {
		return list(get("/api/history?limit=200").get("changeSets")).stream()
			.filter(changeSet -> changeSet.get("cause").asString().equals(cause))
			.findFirst()
			.orElseThrow();
	}

	/** Espera o trabalhador dos pedidos do email dar os {@code names} nomes da demonstração (em uma ou mais alterações). */
	void awaitOrderNames(int names) throws InterruptedException {
		// os ~260 gastos da demonstração são buscados um a um antes de os nomes serem aplicados: no CI lento passou de 20 s
		long deadline = System.nanoTime() + java.time.Duration.ofSeconds(90).toNanos();
		while (System.nanoTime() < deadline) {
			int named = list(get("/api/history?limit=200").get("changeSets")).stream()
				.filter(changeSet -> changeSet.get("cause").asString().equals("ORDERS"))
				.mapToInt(changeSet -> changeSet.get("changeCount").asInt())
				.sum();
			if (named >= names) {
				return;
			}
			Thread.sleep(100);
		}
	}

	/**
	 * A anotação "Dividido com a Bia" que a demonstração põe à mão no mês anterior fica em "Sem categoria" e fora da
	 * rotina: a jornada da coluna estreita (#493, {@code tools/e2e/listas.e2e.mjs}) a procura lá, em qualquer data (#589).
	 */
	void theNoteStaysUncategorizedAndExtraordinary(String previousMonth) {
		JsonNode month = get("/api/month/{period}", previousMonth);
		List<JsonNode> uncategorized = new ArrayList<>();
		for (JsonNode group : month.get("spending")) {
			if (group.get("accountId").isNull()) {
				for (JsonNode part : group.get("parts")) {
					part.get("lines").forEach(uncategorized::add);
				}
			}
		}
		assertThat(uncategorized).as("a transação anotada, em \"Sem categoria\" e fora da rotina")
			.anySatisfy(line -> {
				assertThat(line.get("note").asString()).isEqualTo("Dividido com a Bia");
				assertThat(line.get("extraordinary").asBoolean()).isTrue();
			});
	}

	List<JsonNode> queue(String period) {
		return list(get("/api/review?month={month}", period).get("pending"));
	}

	static List<JsonNode> lines(JsonNode month) {
		List<JsonNode> lines = new ArrayList<>();
		for (JsonNode group : month.get("spending")) {
			for (JsonNode part : group.get("parts")) {
				part.get("lines").forEach(lines::add);
			}
		}
		return lines;
	}

	static BigDecimal money(JsonNode value) {
		return value.decimalValue();
	}

	static List<JsonNode> list(JsonNode array) {
		// as listas de Favorecidos e Regras vêm em página: os itens (#558, etapa 7)
		return StreamSupport.stream((array.has("items") ? array.get("items") : array).spliterator(), false).toList();
	}

	JsonNode get(String uri, Object... variables) {
		return client().get().uri(uri, variables).retrieve().body(JsonNode.class);
	}

	JsonNode post(String uri, Object... variables) {
		return client().post()
			.uri(uri, variables)
			.contentType(MediaType.APPLICATION_JSON)
			.body(Map.of())
			.retrieve()
			.body(JsonNode.class);
	}

	RestClient client() {
		return RestClient.builder()
			.baseUrl("http://localhost:" + port)
			.requestFactory(new JdkClientHttpRequestFactory())
			.build();
	}
}
