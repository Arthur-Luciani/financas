package dev.financas.boot.web.access;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.test.context.TestPropertySource;

import dev.financas.boot.support.FlowTest;

/**
 * O serviço recebe do motor de instalação o endereço do Cofre no tailnet
 * ({@code --cofre.acesso.tailnet-url}; ADR-0025, item 6), e a seção Abrir no celular do Sistema
 * ({@code /sistema#celular}) mostra o QR dele. O Cofre não lê o {@code install.json}: não depende
 * da pasta do instalador.
 */
@TestPropertySource(properties = "cofre.acesso.tailnet-url=https://pc.tailnet.ts.net:7320")
class AccessWithTailnetFlowTest extends FlowTest {

	@Test
	void tellsTheAddressOnTheTailnet() {
		Map<String, Object> access = client().get()
			.uri("/api/sistema/acesso")
			.retrieve()
			.body(new ParameterizedTypeReference<>() {
			});

		assertThat(access).containsEntry("tailnetUrl", "https://pc.tailnet.ts.net:7320");
	}
}
