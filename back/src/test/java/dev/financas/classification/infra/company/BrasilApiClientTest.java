package dev.financas.classification.infra.company;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.sun.net.httpserver.HttpServer;

import dev.financas.classification.application.company.CompanyRegistry.Lookup;

/** O cliente contra um servidor local do JDK: o caminho, o User-Agent e os status. */
class BrasilApiClientTest {

	private HttpServer server;

	private String seenPath;

	private String seenAgent;

	@BeforeEach
	void start() throws IOException {
		server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
		server.createContext("/", exchange -> {
			seenPath = exchange.getRequestURI().getPath();
			seenAgent = exchange.getRequestHeaders().getFirst("User-Agent");
			String cnpj = seenPath.substring(seenPath.lastIndexOf('/') + 1);
			int status = switch (cnpj) {
				case "11222333000181" -> 200;
				case "11222333000262" -> 404;
				default -> 429;
			};
			byte[] body = status == 200
					? Files.readAllBytes(Path.of("src/test/resources/brasilapi/achou.json"))
					: "{}".getBytes(StandardCharsets.UTF_8);
			exchange.sendResponseHeaders(status, body.length);
			exchange.getResponseBody().write(body);
			exchange.close();
		});
		server.start();
	}

	@AfterEach
	void stop() {
		server.stop(0);
	}

	private BrasilApiClient client() {
		return new BrasilApiClient(URI.create("http://127.0.0.1:" + server.getAddress().getPort() + "/"),
				Duration.ZERO);
	}

	@Test
	void asksThePathWithTheCofreUserAgentAndTranslatesTheStatus() {
		BrasilApiClient client = client();

		assertThat(client.lookup("11222333000181")).isInstanceOf(Lookup.Found.class);
		assertThat(seenPath).isEqualTo("/api/cnpj/v1/11222333000181");
		assertThat(seenAgent).startsWith("Cofre");
		assertThat(client.lookup("11222333000262")).isInstanceOf(Lookup.NotFound.class);
		assertThat(client.lookup("11222333000343")).isInstanceOf(Lookup.Unavailable.class);
	}

	@Test
	void networkErrorIsUnavailable() {
		server.stop(0);

		assertThat(client().lookup("11222333000181")).isInstanceOf(Lookup.Unavailable.class);
	}
}
