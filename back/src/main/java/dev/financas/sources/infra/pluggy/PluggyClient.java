package dev.financas.sources.infra.pluggy;

import java.io.IOException;
import java.net.URI;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Supplier;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import dev.financas.sources.application.sync.SourceException;

/**
 * Cliente HTTP da API do Pluggy (só leitura): autenticação, item, contas e transações (o
 * {@code GET /v2/transactions}, por cursor; o {@code /transactions} por página está descontinuado).
 *
 * A {@code apiKey} do {@code POST /auth} fica só em memória e é renovada antes de vencer (ela dura
 * 2 h); se o Pluggy a recusar antes disso, autentica de novo uma vez. As mensagens de erro são para o
 * usuário e nunca trazem a credencial.
 */
public class PluggyClient {

	/** A {@code apiKey} vale 2 h; renova com folga. */
	static final Duration KEY_LIFETIME = Duration.ofMinutes(100);

	private static final int MAX_PAGES = 1_000;

	private final URI baseUrl;

	private final Supplier<Optional<PluggyCredentials>> credentials;

	private final Clock clock;

	private final HttpClient http;

	private final JsonMapper json = mapper();

	private String apiKey;

	private Instant apiKeyUntil;

	/** Os números: o JSON guardado no registro de origem fica com o texto que o Pluggy mandou. */
	public static JsonMapper mapper() {
		return JsonMapper.builder().enable(DeserializationFeature.USE_BIG_DECIMAL_FOR_FLOATS).build();
	}

	public PluggyClient(URI baseUrl, Supplier<Optional<PluggyCredentials>> credentials, Clock clock) {
		this.baseUrl = baseUrl;
		this.credentials = credentials;
		this.clock = clock;
		this.http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(20)).build();
	}

	public JsonNode item(String itemId) {
		return get("/items/" + encode(itemId), "o item");
	}

	public List<JsonNode> accounts(String itemId) {
		List<JsonNode> accounts = new ArrayList<>();
		int page = 1;
		int totalPages;
		do {
			JsonNode body = get("/accounts?itemId=" + encode(itemId) + "&page=" + page, "as contas");
			body.path("results").forEach(accounts::add);
			totalPages = body.path("totalPages").asInt(1);
			page++;
		}
		while (page <= totalPages && page <= MAX_PAGES);
		return accounts;
	}

	/** As transações da conta com data a partir de {@code from}, seguindo o cursor até o fim. */
	public List<JsonNode> transactions(String accountId, LocalDate from) {
		List<JsonNode> transactions = new ArrayList<>();
		Set<String> seen = new HashSet<>();
		String after = null;
		for (int page = 0; page < MAX_PAGES; page++) {
			String path = "/v2/transactions?accountId=" + encode(accountId) + "&dateFrom=" + from
					+ (after == null ? "" : "&after=" + encode(after));
			JsonNode body = get(path, "as transações");
			body.path("results").forEach(transactions::add);
			JsonNode next = body.path("next");
			if (!next.isString() || next.asString().isBlank()) {
				return transactions;
			}
			after = cursorOf(next.asString());
			if (!seen.add(after)) {
				throw new SourceException("O Pluggy repetiu a página das transações");
			}
		}
		throw new SourceException("O Pluggy devolveu páginas demais de transações");
	}

	/**
	 * O cursor da próxima página. A documentação diz que o {@code next} é "a query string pronta" e,
	 * em outro lugar, "o valor a decodificar e passar em {@code after}": aceita as duas formas.
	 */
	static String cursorOf(String next) {
		String query = next.startsWith("?") ? next.substring(1) : next;
		for (String pair : query.split("&", -1)) {
			if (pair.startsWith("after=")) {
				return decode(pair.substring("after=".length()));
			}
		}
		return decode(next);
	}

	/** Só as sequências {@code %XX}: o {@code +} de um cursor em base64 não vira espaço. */
	private static String decode(String value) {
		return URLDecoder.decode(value.replace("+", "%2B"), StandardCharsets.UTF_8);
	}

	private JsonNode get(String path, String what) {
		HttpResponse<String> response = send(HttpRequest.newBuilder(baseUrl.resolve(path)).GET(), true);
		if (response.statusCode() == 404) {
			throw new SourceException("O Pluggy não encontrou " + what + " (" + reason(response) + ")");
		}
		if (response.statusCode() != 200) {
			throw new SourceException(
					"O Pluggy respondeu " + response.statusCode() + " ao ler " + what + " (" + reason(response) + ")");
		}
		return parse(response);
	}

	/** Com a {@code apiKey}; se o Pluggy a recusar, autentica de novo e tenta uma vez mais. */
	private HttpResponse<String> send(HttpRequest.Builder request, boolean retry) {
		HttpResponse<String> response = call(request.copy().header("X-API-KEY", apiKey()).build());
		if (retry && (response.statusCode() == 401 || response.statusCode() == 403)) {
			apiKey = null;
			return send(request, false);
		}
		return response;
	}

	private synchronized String apiKey() {
		Instant now = clock.instant();
		if (apiKey != null && now.isBefore(apiKeyUntil)) {
			return apiKey;
		}
		String key = requestKey();
		apiKey = key;
		apiKeyUntil = now.plus(KEY_LIFETIME);
		return apiKey;
	}

	/**
	 * Autentica com as credenciais configuradas só para saber se o Pluggy as aceita (o teste da tela de
	 * configuração): a {@code apiKey} recebida não é guardada, a de quem já está em uso fica como está.
	 */
	public void authenticate() {
		requestKey();
	}

	private String requestKey() {
		PluggyCredentials keys = credentials.get()
			.orElseThrow(() -> new SourceException("Credenciais do Pluggy não configuradas"));
		String body = json.writeValueAsString(Map.of("clientId", keys.clientId(), "clientSecret", keys.clientSecret()));
		HttpResponse<String> response = call(HttpRequest.newBuilder(baseUrl.resolve("/auth"))
			.header("Content-Type", "application/json")
			.POST(HttpRequest.BodyPublishers.ofString(body))
			.build());
		if (response.statusCode() == 400 || response.statusCode() == 401 || response.statusCode() == 403) {
			throw new SourceException("O Pluggy recusou as credenciais (clientId ou clientSecret)");
		}
		if (response.statusCode() != 200) {
			throw new SourceException("O Pluggy respondeu " + response.statusCode() + " ao autenticar");
		}
		JsonNode key = parse(response).path("apiKey");
		if (!key.isString()) {
			throw new SourceException("O Pluggy não devolveu a chave de acesso");
		}
		return key.asString();
	}

	private HttpResponse<String> call(HttpRequest request) {
		HttpRequest withDefaults = HttpRequest.newBuilder(request, (name, value) -> true)
			.header("Accept", "application/json")
			.timeout(Duration.ofSeconds(60))
			.build();
		try {
			return http.send(withDefaults, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
		}
		catch (IOException e) {
			throw new SourceException("Não foi possível falar com o Pluggy: " + e.getMessage(), e);
		}
		catch (InterruptedException e) {
			Thread.currentThread().interrupt();
			throw new SourceException("A conversa com o Pluggy foi interrompida", e);
		}
	}

	private JsonNode parse(HttpResponse<String> response) {
		try {
			return json.readTree(response.body());
		}
		catch (JacksonException e) {
			throw new SourceException("O Pluggy devolveu uma resposta ilegível", e);
		}
	}

	/** O código e a mensagem do erro do Pluggy, quando vierem. */
	private String reason(HttpResponse<String> response) {
		try {
			JsonNode body = json.readTree(response.body());
			String code = body.path("codeDescription").asString("");
			String message = body.path("message").asString("");
			return (code + " " + message).strip();
		}
		catch (JacksonException e) {
			return "HTTP " + response.statusCode();
		}
	}

	private static String encode(String value) {
		return URLEncoder.encode(value, StandardCharsets.UTF_8);
	}
}
