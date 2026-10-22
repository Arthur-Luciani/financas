package dev.financas.boot.support;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executors;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import tools.jackson.databind.json.JsonMapper;

/**
 * Um GitHub falso (servidor HTTP do JDK) com a lista de releases de um repositório
 * ({@code GET /repos/<dono>/<repo>/releases}), como a API real a devolve: o token no
 * {@code Authorization: Bearer} (401 se não é o esperado), rascunhos, pré-releases, corpo e assets.
 * O estado (as releases, uma falha, uma demora) é mudado pelos testes.
 */
public final class FakeGitHub implements AutoCloseable {

	public static final String REPOSITORY = "dono/repo";

	public static final String TOKEN = "github_pat_de_teste";

	private final HttpServer server;

	private final List<String> requests = new CopyOnWriteArrayList<>();

	private final List<Map<String, Object>> releases = new CopyOnWriteArrayList<>();

	private volatile int failWith;

	private volatile Duration delay = Duration.ZERO;

	public FakeGitHub() {
		try {
			server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
		}
		catch (IOException e) {
			throw new IllegalStateException(e);
		}
		server.createContext("/", this::handle);
		// uma requisição lenta (a demora simulada) não segura as outras
		server.setExecutor(Executors.newCachedThreadPool());
		server.start();
	}

	public URI baseUrl() {
		return URI.create("http://127.0.0.1:" + server.getAddress().getPort());
	}

	/** Sem releases, sem falha e sem demora. */
	public void reset() {
		releases.clear();
		requests.clear();
		failWith = 0;
		delay = Duration.ZERO;
	}

	/** Uma release publicada com o instalador e o SHA256 anexados. */
	public void publish(String tag, String body) {
		release(tag, false, false, body, "App-Setup-" + tag + ".exe", "App-Setup-" + tag + ".exe.sha256",
				"app-" + tag + ".jar");
	}

	public void release(String tag, boolean draft, boolean prerelease, String body, String... assets) {
		Map<String, Object> release = new LinkedHashMap<>();
		release.put("tag_name", tag);
		release.put("draft", draft);
		release.put("prerelease", prerelease);
		release.put("body", body);
		List<Map<String, Object>> files = new ArrayList<>();
		for (String asset : assets) {
			files.add(Map.of("name", asset, "browser_download_url", "https://example.com/" + asset));
		}
		release.put("assets", files);
		releases.addFirst(release);
	}

	/** Toda requisição responde este status (0 volta ao normal). */
	public void failWith(int status) {
		failWith = status;
	}

	public void delay(Duration delay) {
		this.delay = delay;
	}

	/** As requisições recebidas ("GET /repos/...?..."). */
	public List<String> requests() {
		return List.copyOf(requests);
	}

	private void handle(HttpExchange exchange) throws IOException {
		try (exchange) {
			requests.add(exchange.getRequestMethod() + " " + exchange.getRequestURI());
			if (!delay.isZero()) {
				Thread.sleep(delay);
			}
			if (failWith != 0) {
				send(exchange, failWith, Map.of("message", "falha simulada"));
				return;
			}
			if (!("Bearer " + TOKEN).equals(exchange.getRequestHeaders().getFirst("Authorization"))) {
				send(exchange, 401, Map.of("message", "Bad credentials"));
				return;
			}
			if (exchange.getRequestHeaders().getFirst("User-Agent") == null) {
				send(exchange, 403, Map.of("message", "User-Agent obrigatório"));
				return;
			}
			if (!exchange.getRequestURI().getPath().equals("/repos/" + REPOSITORY + "/releases")) {
				send(exchange, 404, Map.of("message", "Not Found"));
				return;
			}
			send(exchange, 200, List.copyOf(releases));
		}
		catch (InterruptedException e) {
			Thread.currentThread().interrupt();
		}
	}

	private static void send(HttpExchange exchange, int status, Object body) throws IOException {
		byte[] bytes = JsonMapper.builder().build().writeValueAsString(body).getBytes(StandardCharsets.UTF_8);
		exchange.getResponseHeaders().add("Content-Type", "application/json");
		exchange.sendResponseHeaders(status, bytes.length);
		try (OutputStream out = exchange.getResponseBody()) {
			out.write(bytes);
		}
	}

	@Override
	public void close() {
		server.stop(0);
	}
}
