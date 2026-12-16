package dev.financas.boot.web.scale;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.StreamSupport;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ObjectNode;

import dev.financas.boot.support.FlowTest;
import dev.financas.boot.support.MutableClock;
import dev.financas.boot.support.sensors.Finding;
import dev.financas.boot.support.sensors.HistoryGenerator;
import dev.financas.boot.support.sensors.ScaleSensor;
import dev.financas.boot.support.sensors.ScaleSensor.History;
import dev.financas.boot.support.sensors.ScaleSensor.Measure;
import dev.financas.boot.support.sensors.SensorMode;
import dev.financas.boot.support.sensors.SensorReport;
import dev.financas.boot.support.sensors.SensorsConfig;
import dev.financas.boot.support.sensors.WorkUnit;
import dev.financas.sources.infra.pluggy.FakePluggy;
import dev.financas.sources.infra.pluggy.PluggyFixtures;

/**
 * O fluxo de escala (ADR-0052, sensores de comandos e de linhas por rota), com pouco histórico: só o mês modelo
 * ({@link HistoryGenerator}) chega na primeira sincronização, pelo {@link FakePluggy}. As rotas quentes pedem esse mês,
 * a transação, o favorecido e a pendente dele, e cada uma é medida na sua unidade de trabalho; as gravações quentes
 * (a revisão da pendente, a correção da transação e o desfazer dessa correção) também (#565). O
 * {@code POST /api/rules} e a sincronização ficam fora, protegidos pelo sensor de comando repetido em falha: a regra nova
 * vale para o histórico inteiro do favorecido, e sincronizar grava o que a fonte trouxe, então as gravações crescem com
 * o histórico por definição (as leituras da regra são as mesmas nas duas medidas; #565, etapa 9). O
 * {@link ScaleManyFlowTest} repete tudo com os onze meses anteriores também, num banco seu; a classe que terminar por
 * último compara as duas medidas ({@link ScaleSensor}).
 *
 * Como as duas medidas têm bancos diferentes, "a mesma transação" é a equivalente: achada no mês pedido pelo mesmo
 * critério (a descrição da transação modelo) nas duas.
 */
@Import(ScaleFlowTest.FixedClock.class)
class ScaleFlowTest extends FlowTest {

	/** Hoje: o mês modelo é o último completo, e a primeira sincronização alcança os doze meses até ele. */
	static final Instant NOW = Instant.parse("2026-10-01T15:00:00Z");

	/** O mês que as rotas pedem. */
	static final YearMonth MONTH = HistoryGenerator.MODEL;

	/** A transação do painel e da busca pelo favorecido: o Pix à empresa de transporte (n.º 6 das fixtures). */
	private static final int PANEL_TRANSACTION = 6;

	/** A pendente que a Revisar classifica: a compra no débito (n.º 3 das fixtures, sem regra que a resolva). */
	private static final int PENDING_TRANSACTION = 3;

	/** A lista de Favorecidos com o filtro "Juntar?" (#574, etapa 3), medida à parte da lista sem filtro. */
	static final String PAYEES_MERGE = "GET /api/payees?filter=MERGE";

	/**
	 * O orçamento de comandos de cada rota quente (#558): o que ela executa hoje, com as linhas iguais com muito histórico.
	 * Uma consulta a mais reprova mesmo sem crescer; quem tira uma consulta baixa o número aqui.
	 */
	static final Map<String, Long> BUDGET = Map.ofEntries(Map.entry("GET /api/transactions/{id}", 1L),
			Map.entry("GET /api/transactions/{id}/resolution", 9L), Map.entry("GET /api/rules/suggestions", 12L),
			Map.entry("GET /api/review", 11L), Map.entry("GET /api/month/{period}", 7L),
			Map.entry("GET /api/transactions", 1L), Map.entry("GET /api/transactions/search", 5L),
			Map.entry("GET /api/payees", 13L), Map.entry(PAYEES_MERGE, 3L), Map.entry("GET /api/rules", 4L),
			Map.entry("GET /api/join-suggestions", 2L), Map.entry("GET /api/overview", 5L),
			Map.entry("POST /api/review/{id}", 24L), Map.entry("POST /api/transactions/{id}/correction", 24L),
			Map.entry("POST /api/history/{id}/undo", 25L));

	/**
	 * As rotas cujas linhas lidas crescem com o histórico, cada uma com o motivo (ADR-0052, item 6): o que devolvem é
	 * limitado pelo que o motivo diz, e não por ler a tabela. As outras rotas leem as mesmas linhas com muito histórico.
	 */
	static final Map<String, String> ROWS_MAY_GROW = Map.of(
			"GET /api/transactions/search", "uma página (50) do favorecido: com pouco histórico a página não enche",
			"GET /api/overview", "um agregado por mês com pendente: um mês a mais, uma linha a mais");

	private static final FakePluggy PLUGGY = new FakePluggy();

	private static final MutableClock CLOCK = new MutableClock(NOW, ZoneId.of("America/Sao_Paulo"));

	@DynamicPropertySource
	static void pluggy(DynamicPropertyRegistry registry) {
		registry.add("cofre.pluggy.base-url", () -> PLUGGY.baseUrl().toString());
		registry.add("cofre.pluggy.client-id", () -> FakePluggy.CLIENT_ID);
		registry.add("cofre.pluggy.client-secret", () -> FakePluggy.CLIENT_SECRET);
	}

	/** Qual das duas medidas esta classe faz. */
	History history() {
		return History.FEW;
	}

	/** O que a fonte tem: só o mês pedido. */
	YearMonth firstMonth() {
		return MONTH;
	}

	@Test
	void theHotRoutesAreMeasuredAskingForTheSameMonth() {
		PLUGGY.reset();
		PLUGGY.updatedAt(NOW);
		List<ObjectNode> history = HistoryGenerator.months(firstMonth(), MONTH);
		PLUGGY.transactions(history);
		PLUGGY.balance(HistoryGenerator.balance(history));
		long connection = api().post(Map.of("itemId", PluggyFixtures.ITEM_ID), "/api/connections")
			.ok()
			.get("connection")
			.get("id")
			.asLong();
		JsonNode sync = api().post(null, "/api/connections/{id}/sync", connection).ok();
		assertThat(list(api().get("/api/transactions?from=2000-01-01&to=2100-12-31").ok()))
			.as("sem abertura de saldo: a âncora bate com o histórico")
			.noneMatch(tx -> list(tx.get("entries")).stream()
				.anyMatch(entry -> "OPENING_BALANCE".equals(entry.path("accountSystem").asString(null))));
		assertThat(sync.get("created").asInt()).as("as transações dos meses sincronizados")
			.isEqualTo(history.size());
		long category = api().post(Map.of("name", "Mercado", "type", "CATEGORY", "klass", "EXPENSE"), "/api/accounts")
			.ok()
			.get("account")
			.get("id")
			.asLong();
		String from = MONTH.atDay(1).toString();
		String to = MONTH.atEndOfMonth().toString();
		List<JsonNode> ofTheMonth = list(api().get("/api/transactions?from={from}&to={to}", from, to).ok());
		long transaction = idOf(ofTheMonth, PANEL_TRANSACTION);
		// o favorecido do painel ganha cadastro, como na tela: é o id que a busca pelo favorecido recebe
		long payee = api().post(Map.of("transactionId", transaction), "/api/payees")
			.ok()
			.get("payee")
			.get("id")
			.asLong();
		List<JsonNode> pending = list(api().get("/api/review?month={month}", MONTH.toString()).ok().get("pending"))
			.stream()
			.map(item -> item.get("transaction"))
			.toList();
		long toReview = idOf(pending, PENDING_TRANSACTION);

		Map<String, Measure> measures = new LinkedHashMap<>();
		List<WorkUnit> seen = new ArrayList<>();
		try {
			measure(measures, seen, "GET /api/transactions/{id}", () -> api().get("/api/transactions/{id}", transaction));
			measure(measures, seen, "GET /api/transactions/{id}/resolution",
					() -> api().get("/api/transactions/{id}/resolution", transaction));
			measure(measures, seen, "GET /api/rules/suggestions",
					() -> api().get("/api/rules/suggestions?transactionId={id}", transaction));
			measure(measures, seen, "GET /api/review", () -> api().get("/api/review?month={month}", MONTH.toString()));
			measure(measures, seen, "GET /api/month/{period}", () -> api().get("/api/month/{period}", MONTH.toString()));
			measure(measures, seen, "GET /api/transactions",
					() -> api().get("/api/transactions?from={from}&to={to}", from, to));
			measure(measures, seen, "GET /api/transactions/search",
					() -> api().get("/api/transactions/search?payeeId={payee}", payee));
			measure(measures, seen, "GET /api/payees", () -> api().get("/api/payees"));
			measure(measures, seen, PAYEES_MERGE, "GET /api/payees", () -> api().get("/api/payees?filter=MERGE"));
			measure(measures, seen, "GET /api/rules", () -> api().get("/api/rules"));
			measure(measures, seen, "GET /api/join-suggestions", () -> api().get("/api/join-suggestions"));
			measure(measures, seen, "GET /api/overview", () -> api().get("/api/overview"));
			// as gravações conferem a resposta: uma recusa mediria o caminho do erro, dentro do orçamento
			measure(measures, seen, "POST /api/review/{id}", () -> api()
				.post(Map.of("scope", "ONLY_THIS", "accountId", category), "/api/review/{id}", toReview)
				.ok());
			long[] correction = new long[1];
			measure(measures, seen, "POST /api/transactions/{id}/correction", () -> correction[0] = api()
				.post(Map.of("scope", "ONLY_THIS", "accountId", category), "/api/transactions/{id}/correction",
						transaction)
				.ok()
				.get("changeSetId")
				.asLong());
			measure(measures, seen, "POST /api/history/{id}/undo",
					() -> api().post(Map.of(), "/api/history/{id}/undo", correction[0]).ok());
		}
		finally {
			// as unidades voltam para os outros sensores, que o FlowTest chama depois do teste
			seen.forEach(WorkUnit::finished);
		}

		List<Finding> findings = ScaleSensor.instance().measured(history(), measures, BUDGET, ROWS_MAY_GROW);
		SensorReport.failIfNeeded(SensorMode.SCALE, findings);
	}

	/** Chama a rota e guarda o que a unidade dela fez; as unidades que terminaram no caminho ficam em {@code seen}. */
	private static void measure(Map<String, Measure> measures, List<WorkUnit> seen, String route, Runnable call) {
		measure(measures, seen, route, route, call);
	}

	/** Mede a rota {@code route} com o nome {@code name}: a mesma rota pedida de outro jeito (um filtro) é outra medida. */
	private static void measure(Map<String, Measure> measures, List<WorkUnit> seen, String name, String route,
			Runnable call) {
		SensorsConfig.awaitRequests(Duration.ofSeconds(5));
		seen.addAll(WorkUnit.drainFinished());
		call.run();
		SensorsConfig.awaitRequests(Duration.ofSeconds(5));
		List<WorkUnit> finished = WorkUnit.drainFinished();
		seen.addAll(finished);
		WorkUnit unit = finished.stream()
			.filter(candidate -> candidate.name().equals(route))
			.reduce((first, second) -> {
				throw new AssertionError("mais de uma unidade de " + route);
			})
			.orElseThrow(() -> new AssertionError("nenhuma unidade de " + route + ": " + finished.stream()
				.map(WorkUnit::name)
				.toList()));
		measures.put(name, Measure.of(unit));
	}

	/** A transação do mês cujo lançamento de fato veio da transação modelo {@code n} das fixtures. */
	private static long idOf(List<JsonNode> transactions, int n) {
		String description = PluggyFixtures.transaction(n).get("description").asString().replaceAll("\\s+", " ");
		List<JsonNode> matching = transactions.stream()
			.filter(tx -> list(tx.get("entries")).stream()
				.anyMatch(entry -> description.equals(entry.path("description").asString(null))))
			.toList();
		assertThat(matching).as("a transação equivalente à modelo %d no mês", n).hasSize(1);
		return matching.getFirst().get("id").asLong();
	}

	private static List<JsonNode> list(JsonNode array) {
		// as listas de Favorecidos e Regras vêm em página: os itens (#558, etapa 7)
		return StreamSupport.stream((array.has("items") ? array.get("items") : array).spliterator(), false).toList();
	}

	@TestConfiguration
	static class FixedClock {

		@Bean
		@Primary
		Clock fixedClock() {
			return CLOCK;
		}

	}

}
