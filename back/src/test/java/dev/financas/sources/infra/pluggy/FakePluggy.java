package dev.financas.sources.infra.pluggy;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ObjectNode;

/**
 * Um Pluggy falso (servidor HTTP do JDK) que serve as fixtures, com o comportamento que a API real
 * mostrou: {@code POST /auth} (401 com credencial errada), a {@code apiKey} no {@code X-API-KEY} (403
 * se inválida), item (404 se não existe), contas e {@code GET /v2/transactions} por cursor. O estado
 * é mudado pelos testes (o que o Pluggy "tem" agora).
 */
public final class FakePluggy implements AutoCloseable {

	public static final String CLIENT_ID = "00000000-0000-4000-8000-0000000000c1";

	public static final String CLIENT_SECRET = "segredo-de-teste";

	private final HttpServer server;

	private final Set<String> validKeys = new HashSet<>();

	private final List<String> requests = new CopyOnWriteArrayList<>();

	private volatile JsonNode item = PluggyFixtures.item();

	private volatile List<ObjectNode> accounts = PluggyFixtures.accounts();

	private volatile List<ObjectNode> transactions = PluggyFixtures.transactions();

	private volatile int pageSize = 500;

	private int keys;

	private int auths;

	public FakePluggy() {
		try {
			server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
		}
		catch (IOException e) {
			throw new IllegalStateException(e);
		}
		server.createContext("/", this::handle);
		server.start();
	}

	public URI baseUrl() {
		return URI.create("http://127.0.0.1:" + server.getAddress().getPort());
	}

	/** Volta ao que as fixtures dizem. */
	public synchronized void reset() {
		item = PluggyFixtures.item();
		accounts = PluggyFixtures.accounts();
		transactions = PluggyFixtures.transactions();
		pageSize = 500;
		requests.clear();
		auths = 0;
	}

	public void item(JsonNode newItem) {
		item = newItem;
	}

	/** O item atualizado de novo pelo Pluggy em {@code at}. */
	public void updatedAt(Instant at) {
		ObjectNode updated = PluggyFixtures.item();
		updated.put("lastUpdatedAt", at.toString());
		item = updated;
	}

	/** O saldo da conta corrente. */
	public void balance(String balance) {
		accounts.getFirst().put("balance", new java.math.BigDecimal(balance));
	}

	public void accounts(List<ObjectNode> newAccounts) {
		accounts = List.copyOf(newAccounts);
	}

	public void transactions(List<ObjectNode> newTransactions) {
		transactions = List.copyOf(newTransactions);
	}

	public List<ObjectNode> transactions() {
		return transactions;
	}

	public void pageSize(int size) {
		pageSize = size;
	}

	/** Invalida as chaves já entregues (como o Pluggy ao vencer a {@code apiKey}). */
	public synchronized void expireKeys() {
		validKeys.clear();
	}

	public synchronized int auths() {
		return auths;
	}

	/** Os pedidos recebidos ("GET /v2/transactions?…"). */
	public List<String> requests() {
		return List.copyOf(requests);
	}

	@Override
	public void close() {
		server.stop(0);
	}

	private void handle(HttpExchange exchange) throws IOException {
		String path = exchange.getRequestURI().getPath();
		String query = exchange.getRequestURI().getRawQuery();
		requests.add(exchange.getRequestMethod() + " " + path + (query == null ? "" : "?" + query));
		Map<String, String> params = params(query);
		try {
			if (path.equals("/auth") && exchange.getRequestMethod().equals("POST")) {
				auth(exchange);
				return;
			}
			if (!validKey(exchange.getRequestHeaders().getFirst("X-API-KEY"))) {
				error(exchange, 403, "API_KEY_MISSING_OR_INVALID", "Missing or invalid authorization token");
				return;
			}
			if (path.startsWith("/items/")) {
				if (path.substring("/items/".length()).equals(item.path("id").asString())) {
					respond(exchange, 200, item.toString());
				}
				else {
					error(exchange, 404, "ITEM_NOT_FOUND", "item not found");
				}
			}
			else if (path.equals("/accounts")) {
				ObjectNode body = PluggyFixtures.JSON.createObjectNode();
				body.put("total", accounts.size()).put("totalPages", 1).put("page", 1);
				body.putArray("results").addAll(accounts);
				respond(exchange, 200, body.toString());
			}
			else if (path.equals("/v2/transactions")) {
				transactionsPage(exchange, params);
			}
			else {
				error(exchange, 404, "NOT_FOUND", "not found");
			}
		}
		finally {
			exchange.close();
		}
	}

	private synchronized void auth(HttpExchange exchange) throws IOException {
		JsonNode body = PluggyFixtures.JSON.readTree(exchange.getRequestBody());
		if (!CLIENT_ID.equals(body.path("clientId").asString(null))
				|| !CLIENT_SECRET.equals(body.path("clientSecret").asString(null))) {
			error(exchange, 401, "CLIENT_KEYS_UNAUTHORIZED", "client keys are invalid");
			return;
		}
		auths++;
		keys++;
		String key = "chave-" + keys;
		validKeys.add(key);
		respond(exchange, 200, "{\"apiKey\":\"" + key + "\"}");
	}

	private synchronized boolean validKey(String key) {
		return key != null && validKeys.contains(key);
	}

	/** Filtra pela conta e pela data (o dia em UTC, como o Pluggy filtra) e pagina por cursor. */
	private void transactionsPage(HttpExchange exchange, Map<String, String> params) throws IOException {
		String accountId = params.get("accountId");
		LocalDate from = params.containsKey("dateFrom") ? LocalDate.parse(params.get("dateFrom")) : LocalDate.MIN;
		List<ObjectNode> matching = new ArrayList<>();
		for (ObjectNode tx : transactions) {
			LocalDate day = LocalDate.ofInstant(Instant.parse(tx.path("date").asString()), ZoneOffset.UTC);
			if (tx.path("accountId").asString().equals(accountId) && !day.isBefore(from)) {
				matching.add(tx);
			}
		}
		int offset = params.containsKey("after")
				? Integer.parseInt(new String(Base64.getDecoder().decode(params.get("after")), StandardCharsets.UTF_8))
				: 0;
		int end = Math.min(offset + pageSize, matching.size());
		ObjectNode body = PluggyFixtures.JSON.createObjectNode();
		body.putArray("results").addAll(matching.subList(offset, end));
		if (end < matching.size()) {
			String cursor = Base64.getEncoder().encodeToString(String.valueOf(end).getBytes(StandardCharsets.UTF_8));
			body.put("next", URLEncoder.encode(cursor, StandardCharsets.UTF_8));
		}
		else {
			body.putNull("next");
		}
		respond(exchange, 200, body.toString());
	}

	private static void error(HttpExchange exchange, int status, String code, String message) throws IOException {
		respond(exchange, status,
				"{\"code\":" + status + ",\"codeDescription\":\"" + code + "\",\"message\":\"" + message + "\"}");
	}

	private static void respond(HttpExchange exchange, int status, String body) throws IOException {
		byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
		exchange.getResponseHeaders().set("Content-Type", "application/json");
		exchange.sendResponseHeaders(status, bytes.length);
		try (OutputStream out = exchange.getResponseBody()) {
			out.write(bytes);
		}
	}

	private static Map<String, String> params(String query) {
		Map<String, String> params = new HashMap<>();
		if (query != null) {
			for (String pair : query.split("&", -1)) {
				int eq = pair.indexOf('=');
				if (eq > 0) {
					params.put(pair.substring(0, eq), URLDecoder.decode(pair.substring(eq + 1), StandardCharsets.UTF_8));
				}
			}
		}
		return params;
	}
}
