package dev.financas.boot.web.access;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.core.ParameterizedTypeReference;

import dev.financas.boot.support.FlowTest;

/**
 * Sem o Tailscale (o desenvolvimento, ou o serviço instalado sem o celular), o Cofre não tem
 * endereço fora deste PC: a seção Abrir no celular do Sistema explica que ele abre só aqui.
 */
class AccessFlowTest extends FlowTest {

	@Test
	void withoutTheTailscaleThereIsNoPhoneAddress() {
		Map<String, Object> access = client().get()
			.uri("/api/sistema/acesso")
			.retrieve()
			.body(new ParameterizedTypeReference<>() {
			});

		assertThat(access).containsEntry("tailnetUrl", null);
	}
}
