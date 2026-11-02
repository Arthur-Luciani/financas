package dev.financas.sources.web;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

import dev.financas.sources.infra.pluggy.FakePluggy;

/** Com as credenciais nas variáveis de ambiente (aqui, as propriedades), o estado diz que vêm do ambiente (ADR-0044). */
class PluggySettingsEnvironmentFlowTest extends SourcesFlowTest {

	@Test
	void theStateSaysTheCredentialsComeFromTheEnvironmentAndTheTestUsesThem() {
		assertThat(api().get("/api/connections/settings").ok().get("fromEnvironment").asBoolean()).isTrue();
		assertThat(api().get("/api/connections/settings").ok().toString()).doesNotContain(FakePluggy.CLIENT_SECRET);
		assertThat(api().post(null, "/api/connections/settings/test").ok().get("ok").asBoolean()).isTrue();
	}
}
