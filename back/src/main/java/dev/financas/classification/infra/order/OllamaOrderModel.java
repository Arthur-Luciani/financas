package dev.financas.classification.infra.order;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import dev.financas.classification.application.order.OrderModel;
import dev.financas.classification.application.order.SettingsCheck;

/**
 * O modelo local dos pedidos, pelo Ollama (ADR-0044): {@code POST {ollama}/api/generate} com o template do
 * NuExtract 3 e o texto do email, sem streaming e com temperatura zero. O modelo devolve só {@code é pedido} (sim ou
 * não) e os {@code itens}; o resto é código comum. O texto do email nunca vai para o log, e o endereço do Ollama só
 * vale na própria máquina ({@link EmailSettings}). O perfil {@code demo} não o tem.
 *
 * Heurística: é pedido o email que o modelo local diz ser pedido (docs/heuristicas.md). O template define o que é
 * pedido (confirmação de compra ou de pagamento de um pedido) e o que não é (aviso de envio sem itens, aviso de Pix,
 * falha de pagamento, promoção, newsletter); a qualidade da leitura é do modelo, conferida à mão no PC.
 */
@Component
@Profile("!demo")
public class OllamaOrderModel implements OrderModel {

	private static final Logger log = LoggerFactory.getLogger(OllamaOrderModel.class);

	/**
	 * O template do NuExtract 3 (model card em huggingface.co/numind/NuExtract3): a estrutura do JSON de saída, com o
	 * tipo de cada folha. {@code é pedido} é uma escolha entre "sim" e "não"; {@code itens} é uma lista de textos
	 * como aparecem no email. Fica em constante: é ele que diz ao modelo o que é um pedido.
	 */
	static final String TEMPLATE = """
			{
			  "é pedido": ["sim", "não"],
			  "itens": ["verbatim-string"]
			}""";

	/**
	 * As instruções do NuExtract 3 (o campo {@code instructions} do model card). "sim" só para o email que confirma
	 * uma compra ou o pagamento de um pedido; avisos e promoções são "não" e não têm itens.
	 */
	static final String INSTRUCTIONS = """
			O texto é um email. Responda "sim" em "é pedido" apenas se o email confirma uma compra ou o pagamento de um \
			pedido e lista o que foi comprado. Responda "não" para aviso de envio sem itens, aviso de Pix ou de \
			transferência, falha ou recusa de pagamento, promoção, newsletter e qualquer outro email. Em "itens" \
			liste o que foi comprado, um texto por item, sem preço; se não é pedido, deixe a lista vazia.""";

	/** O contexto pedido ao Ollama: o texto (até {@code MailText.MAX_CHARS}) mais as instruções cabem; o padrão dele trunca. */
	static final int NUM_CTX = 8192;

	private final Supplier<EmailSettings.Model> settings;

	private final HttpClient http;

	private final Duration timeout;

	private final JsonMapper json = JsonMapper.builder().build();

	@Autowired
	public OllamaOrderModel(EmailSettings settings) {
		this(settings::model, Duration.ofSeconds(5), Duration.ofSeconds(120));
	}

	/** Para os testes: o endereço, o modelo e os tempos vêm de fora. */
	OllamaOrderModel(Supplier<EmailSettings.Model> settings, Duration connect, Duration timeout) {
		this.settings = settings;
		this.http = HttpClient.newBuilder().connectTimeout(connect).build();
		this.timeout = timeout;
	}

	@Override
	public String name() {
		return settings.get().name();
	}

	@Override
	public Result extract(String text) {
		EmailSettings.Model model = settings.get();
		try {
			String body = json.writeValueAsString(Map.of("model", model.name(), "prompt", prompt(text), "stream", false,
					"format", "json", "options", Map.of("temperature", 0, "num_ctx", NUM_CTX)));
			HttpRequest request = HttpRequest.newBuilder(endpoint(model, "/api/generate"))
				.header("Content-Type", "application/json")
				.timeout(timeout)
				.POST(HttpRequest.BodyPublishers.ofString(body))
				.build();
			HttpResponse<String> response = http.send(request, HttpResponse.BodyHandlers.ofString());
			if (response.statusCode() == 404) {
				return new Result.Failed("o modelo " + model.name() + " não está baixado: rode `ollama pull "
						+ model.name() + "`");
			}
			if (response.statusCode() != 200) {
				return new Result.Failed("o Ollama respondeu HTTP " + response.statusCode());
			}
			return parse(response.body());
		}
		catch (HttpTimeoutException e) {
			return new Result.Failed("o Ollama não respondeu a tempo");
		}
		catch (IOException e) {
			return new Result.Failed("o Ollama não está no ar em " + model.baseUrl());
		}
		catch (InterruptedException e) {
			Thread.currentThread().interrupt();
			return new Result.Failed("a leitura foi interrompida");
		}
	}

	@Override
	public SettingsCheck checkServer() {
		return tags(settings.get()).check;
	}

	@Override
	public SettingsCheck checkModel() {
		EmailSettings.Model model = settings.get();
		Tags tags = tags(model);
		if (!tags.check.ok()) {
			return tags.check;
		}
		if (tags.names.stream().anyMatch(name -> name.equals(model.name()) || name.equals(model.name() + ":latest"))) {
			return SettingsCheck.ok("O modelo " + model.name() + " está baixado.");
		}
		return SettingsCheck.failed("O modelo " + model.name() + " não está baixado: rode `ollama pull " + model.name() + "`.");
	}

	private record Tags(SettingsCheck check, List<String> names) {
	}

	/** {@code GET {ollama}/api/tags}: o Ollama responde e quais modelos tem. */
	private Tags tags(EmailSettings.Model model) {
		try {
			HttpRequest request = HttpRequest.newBuilder(endpoint(model, "/api/tags")).timeout(Duration.ofSeconds(10)).GET().build();
			HttpResponse<String> response = http.send(request, HttpResponse.BodyHandlers.ofString());
			if (response.statusCode() != 200) {
				return new Tags(SettingsCheck.failed("O Ollama respondeu HTTP " + response.statusCode() + " em " + model.baseUrl() + "."),
						List.of());
			}
			List<String> names = new ArrayList<>();
			for (JsonNode entry : json.readTree(response.body()).path("models")) {
				names.add(entry.path("name").asString(""));
			}
			return new Tags(SettingsCheck.ok("O Ollama está no ar em " + model.baseUrl() + "."), names);
		}
		catch (HttpTimeoutException e) {
			return new Tags(SettingsCheck.failed("O Ollama não respondeu a tempo em " + model.baseUrl() + "."), List.of());
		}
		catch (IOException | RuntimeException e) {
			return new Tags(SettingsCheck.failed("O Ollama não está no ar em " + model.baseUrl() + ". Abra o Ollama e tente de novo."),
					List.of());
		}
		catch (InterruptedException e) {
			Thread.currentThread().interrupt();
			return new Tags(SettingsCheck.failed("O teste foi interrompido."), List.of());
		}
	}

	static String prompt(String text) {
		return INSTRUCTIONS + "\n\n### Template:\n" + TEMPLATE + "\n\n### Text:\n" + text + "\n";
	}

	private Result parse(String responseBody) {
		try {
			JsonNode answer = json.readTree(json.readTree(responseBody).path("response").asString(""));
			boolean order = "sim".equalsIgnoreCase(answer.path("é pedido").asString("").strip());
			List<String> items = new ArrayList<>();
			for (JsonNode item : answer.path("itens")) {
				if (item.isString() && !item.asString().isBlank()) {
					items.add(item.asString().strip());
				}
			}
			return new Result.Extracted(order, items);
		}
		catch (RuntimeException e) {
			log.warn("O modelo devolveu algo que não é o JSON esperado");
			return new Result.Extracted(false, List.of());
		}
	}

	private static URI endpoint(EmailSettings.Model model, String path) {
		return URI.create(model.baseUrl().replaceAll("/+$", "") + path);
	}
}
