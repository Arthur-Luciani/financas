package dev.financas.boot.infra.demo;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.sun.net.httpserver.HttpServer;

import dev.financas.boot.CofreApplication;

/**
 * A prova do isolamento (ADR-0024, item 2): o app sobe num processo filho com o perfil {@code demo}, num
 * {@code user.home} e num {@code ProgramData} falsos cheios de sentinelas (o que seria o Cofre real e o
 * instalado), com as variáveis de credencial e de banco apontando para elas e a URL do Pluggy apontando
 * para uma armadilha. No fim, nada fora da pasta da demonstração mudou e a armadilha não recebeu pedido.
 */
class DemoIsolationProcessTest {

	@TempDir
	Path root;

	@Test
	void theDemoNeverTouchesTheRealDataNorCallsPluggy() throws Exception {
		Path home = root.resolve("home");
		Path programData = root.resolve("ProgramData");
		Path demoDir = root.resolve("demo");
		Files.createDirectories(home.resolve(".financas"));
		Path dados = Files.createDirectories(programData.resolve("Domus/Cofre/dados"));
		Files.createDirectories(programData.resolve("Domus/apps"));
		Path realDb = Files.writeString(home.resolve(".financas/cofre.db"), "SENTINELA-banco-dev");
		Files.writeString(home.resolve(".financas/financas.db"), "SENTINELA-app-antigo");
		Files.writeString(home.resolve(".financas/pluggy.properties"),
				"clientId=SENTINELA-id\nclientSecret=SENTINELA-segredo\nitemId=SENTINELA-item\n");
		Files.writeString(dados.resolve("cofre.db"), "SENTINELA-banco-instalado");
		Files.writeString(dados.resolve("pluggy.properties"),
				"clientId=SENTINELA-id\nclientSecret=SENTINELA-segredo\nitemId=SENTINELA-item\n");
		Files.writeString(dados.resolve("atualizacao.properties"), "token=SENTINELA-token-github\n");
		Files.writeString(programData.resolve("Domus/apps/cofre.json"), "{\"sentinela\":true}");
		Map<String, String> homeBefore = snapshot(home);
		Map<String, String> programDataBefore = snapshot(programData);

		List<String> trapped = new CopyOnWriteArrayList<>();
		HttpServer trap = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
		trap.createContext("/", exchange -> {
			trapped.add(exchange.getRequestMethod() + " " + exchange.getRequestURI());
			exchange.sendResponseHeaders(500, -1);
			exchange.close();
		});
		trap.start();
		int port;
		try (ServerSocket socket = new ServerSocket(0, 0, InetAddress.getLoopbackAddress())) {
			port = socket.getLocalPort();
		}
		Path log = root.resolve("filho.log");
		String java = Path.of(System.getProperty("java.home"), "bin", "java").toString();
		String classPath = System.getProperty("surefire.test.class.path", System.getProperty("java.class.path"));
		ProcessBuilder builder = new ProcessBuilder(java, "-Duser.home=" + home, "-cp", classPath,
				CofreApplication.class.getName(), "--spring.profiles.active=demo", "--server.port=" + port,
				"--cofre.demo.dir=" + demoDir, "--cofre.data.db-path=" + realDb,
				"--cofre.pluggy.credentials-file=" + dados.resolve("pluggy.properties"),
				"--cofre.update.token-file=" + dados.resolve("atualizacao.properties"))
			.redirectErrorStream(true)
			.redirectOutput(log.toFile());
		builder.environment().put("ProgramData", programData.toString());
		builder.environment().put("PLUGGY_CLIENT_ID", "SENTINELA-id-env");
		builder.environment().put("PLUGGY_CLIENT_SECRET", "SENTINELA-segredo-env");
		builder.environment().put("COFRE_DATA_DBPATH", dados.resolve("cofre.db").toString());
		builder.environment().put("COFRE_PLUGGY_BASEURL", "http://127.0.0.1:" + trap.getAddress().getPort());
		Process process = builder.start();
		try {
			HttpClient http = HttpClient.newHttpClient();
			String health = waitForHealth(http, port, process, log);
			assertThat(health).contains("\"demo\":true");

			HttpResponse<String> connections = get(http, port, "/api/connections");
			assertThat(connections.statusCode()).isEqualTo(200);
			// sincroniza cada conexão que existir (na D1 não há nenhuma)
			for (String id : idsOf(connections.body())) {
				post(http, port, "/api/connections/" + id + "/sync");
			}
		}
		finally {
			process.destroyForcibly().waitFor();
			trap.stop(0);
		}

		assertThat(trapped).as("pedidos que chegaram ao falso Pluggy").isEmpty();
		assertThat(snapshot(home)).as("user.home falso").isEqualTo(homeBefore);
		assertThat(snapshot(programData)).as("ProgramData falso").isEqualTo(programDataBefore);
		try (Stream<Path> files = Files.list(demoDir)) {
			assertThat(files.map(path -> path.getFileName().toString()).toList())
				.anyMatch(name -> name.startsWith("cofre-demo-") && name.endsWith(".db"));
		}
	}

	private static String waitForHealth(HttpClient http, int port, Process process, Path log) throws Exception {
		Instant deadline = Instant.now().plus(Duration.ofSeconds(120));
		while (Instant.now().isBefore(deadline)) {
			if (!process.isAlive()) {
				throw new AssertionError("O app da demonstração encerrou (" + process.exitValue() + "):\n"
						+ Files.readString(log, StandardCharsets.UTF_8));
			}
			try {
				HttpResponse<String> response = get(http, port, "/api/health");
				if (response.statusCode() == 200) {
					return response.body();
				}
			}
			catch (IOException e) {
				// ainda subindo
			}
			Thread.sleep(500);
		}
		throw new AssertionError(
				"O app da demonstração não respondeu em 120 s:\n" + Files.readString(log, StandardCharsets.UTF_8));
	}

	private static HttpResponse<String> get(HttpClient http, int port, String path) throws Exception {
		return http.send(HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + path)).GET().build(),
				HttpResponse.BodyHandlers.ofString());
	}

	private static void post(HttpClient http, int port, String path) throws Exception {
		http.send(HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + path))
			.header("Content-Type", "application/json")
			.POST(HttpRequest.BodyPublishers.ofString("{}"))
			.build(), HttpResponse.BodyHandlers.ofString());
	}

	private static List<String> idsOf(String json) {
		Matcher matcher = Pattern.compile("\"id\"\\s*:\\s*\"?([\\w-]+)\"?").matcher(json);
		List<String> ids = new ArrayList<>();
		while (matcher.find()) {
			ids.add(matcher.group(1));
		}
		return ids;
	}

	/** Cada arquivo e pasta da árvore: caminho relativo → hash do conteúdo e data de modificação. */
	private static Map<String, String> snapshot(Path tree) throws Exception {
		Map<String, String> result = new TreeMap<>();
		try (Stream<Path> walk = Files.walk(tree)) {
			for (Path path : (Iterable<Path>) walk::iterator) {
				String hash = Files.isRegularFile(path)
						? HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(path)))
						: "pasta";
				result.put(tree.relativize(path).toString(), hash + " @ " + Files.getLastModifiedTime(path));
			}
		}
		return result;
	}
}
