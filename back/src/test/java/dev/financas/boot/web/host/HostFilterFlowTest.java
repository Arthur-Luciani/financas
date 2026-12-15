package dev.financas.boot.web.host;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import dev.financas.boot.support.FlowTest;

/**
 * O Cofre só atende os nomes da lista ({@code localhost}, {@code 127.0.0.1} e os do tailnet): um
 * site que aponta o próprio nome para 127.0.0.1 (DNS rebinding) recebe 403, na SPA e na API.
 *
 * O HTTP vai cru pelo socket: o HttpClient do JDK não deixa escolher o cabeçalho {@code Host}.
 */
class HostFilterFlowTest extends FlowTest {

	@ParameterizedTest
	@CsvSource({ "localhost, /api/health", "localhost, /", "127.0.0.1, /api/health",
			"cofre.tailnet.ts.net:7320, /api/health", "cofre.tailnet.ts.net:7320, /", "LOCALHOST, /api/health" })
	void allowedHostsAreServed(String host, String path) throws IOException {
		Raw response = get(host.contains(":") ? host : host + ":" + port(), path);

		assertThat(response.status()).isEqualTo(200);
	}

	@ParameterizedTest
	@CsvSource({ "evil.com, /api/health", "evil.com, /", "evil-ts.net, /api/health", "ts.net.evil.com, /",
			"192.168.0.10:7320, /api/health" })
	void otherHostsAreRefusedInTheApiFormat(String host, String path) throws IOException {
		Raw response = get(host, path);

		assertThat(response.status()).isEqualTo(403);
		assertThat(response.contentType()).startsWith("application/json");
		assertThat(response.cacheControl()).isEqualTo("no-store");
		assertThat(response.body()).contains("\"code\":\"HOST_NOT_ALLOWED\"").contains("\"message\":\"");
	}

	private Raw get(String host, String path) throws IOException {
		try (Socket socket = new Socket(InetAddress.getLoopbackAddress(), port())) {
			OutputStream out = socket.getOutputStream();
			out.write(("GET " + path + " HTTP/1.1\r\nHost: " + host + "\r\nConnection: close\r\n\r\n")
				.getBytes(StandardCharsets.US_ASCII));
			out.flush();
			InputStream in = socket.getInputStream();
			String text = new String(in.readAllBytes(), StandardCharsets.UTF_8);
			int status = Integer.parseInt(text.substring(9, 12));
			int headersEnd = text.indexOf("\r\n\r\n");
			String headers = text.substring(0, headersEnd);
			return new Raw(status, header(headers, "Content-Type"), header(headers, "Cache-Control"),
					text.substring(headersEnd + 4));
		}
	}

	private static String header(String headers, String name) {
		String prefix = name + ":";
		return headers.lines()
			.filter(line -> line.regionMatches(true, 0, prefix, 0, prefix.length()))
			.map(line -> line.substring(prefix.length()).strip())
			.findFirst()
			.orElse("");
	}

	private record Raw(int status, String contentType, String cacheControl, String body) {
	}
}
