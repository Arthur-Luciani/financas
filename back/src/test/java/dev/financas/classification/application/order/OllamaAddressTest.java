package dev.financas.classification.application.order;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

/** O {@code host:porta} que a bandeja passa ao Ollama (ADR-0054): só da própria máquina, com a porta do endereço. */
class OllamaAddressTest {

	@Test
	void theHostAndThePortComeFromTheAddress() {
		assertThat(OllamaAddress.hostAndPort("http://127.0.0.1:11500")).contains("127.0.0.1:11500");
		assertThat(OllamaAddress.hostAndPort("http://localhost:11434")).contains("localhost:11434");
		assertThat(OllamaAddress.hostAndPort("LOCALHOST:11500")).contains("LOCALHOST:11500");
		assertThat(OllamaAddress.hostAndPort("  http://localhost:11500/  ")).contains("localhost:11500");
		assertThat(OllamaAddress.hostAndPort("http://[::1]:11500")).contains("[::1]:11500");
	}

	@Test
	void withoutAPortTheSchemeOnesIsUsedBecauseThatIsWhereTheClientConnects() {
		assertThat(OllamaAddress.hostAndPort("http://localhost")).contains("localhost:80");
		assertThat(OllamaAddress.hostAndPort("https://localhost")).contains("localhost:443");
		assertThat(OllamaAddress.hostAndPort("localhost")).contains("localhost:80");
	}

	@Test
	void anAddressFromOutsideTheMachineNeverGoesToTheTray() {
		assertThat(OllamaAddress.hostAndPort("http://exemplo.com:11434")).isEmpty();
		assertThat(OllamaAddress.hostAndPort("http://192.168.0.5:11434")).isEmpty();
		assertThat(OllamaAddress.hostAndPort("http://0.0.0.0:11434")).isEmpty();
		assertThat(OllamaAddress.hostAndPort("ftp://localhost:21")).isEmpty();
		assertThat(OllamaAddress.hostAndPort("não é url")).isEmpty();
	}
}
