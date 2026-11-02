package dev.financas.classification.infra.order;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import com.sun.net.httpserver.HttpServer;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import dev.financas.classification.application.order.OrderModel;
import dev.financas.classification.application.order.OrderModel.Result;

/** O cliente do Ollama contra um servidor HTTP do JDK: teste nenhum fala com o Ollama de verdade. */
class OllamaOrderModelTest {

	private HttpServer server;

	private final AtomicReference<String> received = new AtomicReference<>();

	@AfterEach
	void stop() {
		if (server != null) {
			server.stop(0);
		}
	}

	private OrderModel model(int status, String body, Duration timeout, long delayMillis) throws IOException {
		server = HttpServer.create(new InetSocketAddress(java.net.InetAddress.getLoopbackAddress(), 0), 0);
		server.createContext("/api/generate", exchange -> {
			received.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
			try {
				Thread.sleep(delayMillis);
			}
			catch (InterruptedException e) {
				Thread.currentThread().interrupt();
			}
			byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
			exchange.sendResponseHeaders(status, bytes.length);
			exchange.getResponseBody().write(bytes);
			exchange.close();
		});
		server.start();
		String base = "http://127.0.0.1:" + server.getAddress().getPort();
		return new OllamaOrderModel(() -> new EmailSettings.Model("meu-modelo", base), Duration.ofSeconds(2), timeout);
	}

	private OrderModel model(int status, String body) throws IOException {
		return model(status, body, Duration.ofSeconds(5), 0);
	}

	private static String generate(String response) {
		return "{\"response\": " + tools.jackson.databind.json.JsonMapper.builder().build().writeValueAsString(response)
				+ "}";
	}

	@Test
	void aGoodAnswerIsExtractedAndTheRequestCarriesTheModelAndTheText() throws IOException {
		OrderModel model = model(200, generate("{\"é pedido\": \"sim\", \"itens\": [\"Fone de ouvido com fio\"]}"));

		Result result = model.extract("Seu pedido\nTotal R$ 42,90");

		assertThat(result).isEqualTo(new Result.Extracted(true, List.of("Fone de ouvido com fio")));
		assertThat(received.get()).contains("\"model\":\"meu-modelo\"")
			.contains("\"stream\":false")
			.contains("Total R$ 42,90")
			.contains("\"temperature\":0")
			.contains("\"num_ctx\":8192");
	}

	@Test
	void notAnOrderComesBackAsSuch() throws IOException {
		Result result = model(200, generate("{\"é pedido\": \"não\", \"itens\": []}")).extract("Pix recebido");

		assertThat(result).isEqualTo(new Result.Extracted(false, List.of()));
	}

	@Test
	void anAnswerThatIsNotTheExpectedJsonIsNotAnOrder() throws IOException {
		assertThat(model(200, generate("isso não é json")).extract("x")).isEqualTo(new Result.Extracted(false, List.of()));
	}

	@Test
	void aMissingModelTellsToPullIt() throws IOException {
		Result result = model(404, "{\"error\":\"model not found\"}").extract("x");

		assertThat(result).isInstanceOfSatisfying(Result.Failed.class,
				failed -> assertThat(failed.reason()).contains("ollama pull meu-modelo"));
	}

	@Test
	void aServerErrorFails() throws IOException {
		assertThat(model(500, "{}").extract("x")).isInstanceOfSatisfying(Result.Failed.class,
				failed -> assertThat(failed.reason()).contains("500"));
	}

	@Test
	void aRefusedConnectionFails() {
		OrderModel model = new OllamaOrderModel(() -> new EmailSettings.Model("m", "http://127.0.0.1:9"),
				Duration.ofSeconds(2), Duration.ofSeconds(2));

		assertThat(model.extract("x")).isInstanceOfSatisfying(Result.Failed.class,
				failed -> assertThat(failed.reason()).contains("não está no ar"));
	}

	@Test
	void aSlowAnswerTimesOut() throws IOException {
		OrderModel model = model(200, generate("{}"), Duration.ofMillis(200), 1500);

		assertThat(model.extract("x")).isInstanceOfSatisfying(Result.Failed.class,
				failed -> assertThat(failed.reason()).contains("a tempo"));
	}

	@Test
	void onlyTheOwnMachineIsAValidOllamaAddress() {
		assertThat(dev.financas.classification.application.order.OllamaAddress.isLocal("http://localhost:11434")).isTrue();
		assertThat(dev.financas.classification.application.order.OllamaAddress.isLocal("localhost:11434")).isTrue();
		assertThat(dev.financas.classification.application.order.OllamaAddress.isLocal("http://127.0.0.1:11434")).isTrue();
		assertThat(dev.financas.classification.application.order.OllamaAddress.isLocal("http://[::1]:11434")).isTrue();
		assertThat(dev.financas.classification.application.order.OllamaAddress.isLocal("http://exemplo.com:11434")).isFalse();
		assertThat(dev.financas.classification.application.order.OllamaAddress.isLocal("http://192.168.0.5:11434")).isFalse();
		assertThat(dev.financas.classification.application.order.OllamaAddress.isLocal("ftp://localhost")).isFalse();
		assertThat(dev.financas.classification.application.order.OllamaAddress.isLocal("não é url")).isFalse();
	}

	private OrderModel tagsModel(int status, String body) throws IOException {
		server = HttpServer.create(new InetSocketAddress(java.net.InetAddress.getLoopbackAddress(), 0), 0);
		server.createContext("/api/tags", exchange -> {
			byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
			exchange.sendResponseHeaders(status, bytes.length);
			exchange.getResponseBody().write(bytes);
			exchange.close();
		});
		server.start();
		String base = "http://127.0.0.1:" + server.getAddress().getPort();
		return new OllamaOrderModel(() -> new EmailSettings.Model("meu-modelo", base), Duration.ofSeconds(2),
				Duration.ofSeconds(5));
	}

	@Test
	void theServerCheckPassesWhenTagsAnswers() throws IOException {
		assertThat(tagsModel(200, "{\"models\":[]}").checkServer().ok()).isTrue();
	}

	@Test
	void theModelCheckFindsTheModelWithOrWithoutLatest() throws IOException {
		assertThat(tagsModel(200, "{\"models\":[{\"name\":\"meu-modelo\"}]}").checkModel().ok()).isTrue();
		server.stop(0);
		assertThat(tagsModel(200, "{\"models\":[{\"name\":\"meu-modelo:latest\"}]}").checkModel().ok()).isTrue();
	}

	@Test
	void theModelCheckTellsToPullAMissingModel() throws IOException {
		var check = tagsModel(200, "{\"models\":[{\"name\":\"outro\"}]}").checkModel();

		assertThat(check.ok()).isFalse();
		assertThat(check.message()).contains("ollama pull meu-modelo");
	}

	@Test
	void theChecksFailWhenTheOllamaIsDownOrAnswersAnError() throws IOException {
		OrderModel down = new OllamaOrderModel(() -> new EmailSettings.Model("m", "http://127.0.0.1:9"),
				Duration.ofSeconds(2), Duration.ofSeconds(2));
		assertThat(down.checkServer().ok()).isFalse();
		assertThat(down.checkModel().message()).contains("não está no ar");

		var error = tagsModel(500, "{}").checkServer();
		assertThat(error.ok()).isFalse();
		assertThat(error.message()).contains("500");
	}
}
