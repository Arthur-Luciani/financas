package dev.financas.sources.web.connection;

import org.jspecify.annotations.Nullable;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import dev.financas.sources.application.connection.PluggySettingsStore;
import dev.financas.sources.application.connection.PluggySettingsUseCase;

/**
 * A configuração do Pluggy pela tela Sistema (ADR-0044): ler, gravar e testar. O {@code clientSecret} é só de
 * escrita: nenhuma resposta o traz. A gravação e o teste só aceitam JSON, para um site aberto no navegador não gravar
 * nem disparar autenticação sem preflight.
 */
@RestController
@RequestMapping("/api/connections/settings")
class ConnectionSettingsController {

	private final PluggySettingsUseCase settings;

	ConnectionSettingsController(PluggySettingsUseCase settings) {
		this.settings = settings;
	}

	@GetMapping
	PluggySettingsView get() {
		return PluggySettingsView.of(settings.state());
	}

	@PutMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
	PluggySettingsView put(@RequestBody PluggySettingsInput body) {
		return PluggySettingsView.of(settings
			.save(new PluggySettingsStore.Update(body.clientId(), body.clientSecret(), body.itemId(), body.since())));
	}

	@PostMapping(path = "/test", consumes = MediaType.APPLICATION_JSON_VALUE)
	SettingsTestView test() {
		PluggySettingsStore.TestResult result = settings.test();
		return new SettingsTestView(result.ok(), result.message());
	}

	/** {@code null} mantém o gravado; {@code ""} apaga; o segredo vazio ou ausente mantém. */
	record PluggySettingsInput(@Nullable String clientId, @Nullable String clientSecret, @Nullable String itemId,
			@Nullable String since) {

		@Override
		public String toString() {
			return "PluggySettingsInput[clientId=" + clientId + ", clientSecret=***]";
		}
	}

	/** O estado sem o segredo: {@code secretConfigured} diz só se há um. */
	record PluggySettingsView(String clientId, boolean secretConfigured, String itemId, String since, String file,
			boolean fromEnvironment) {

		static PluggySettingsView of(PluggySettingsStore.State state) {
			return new PluggySettingsView(state.clientId(), state.secretConfigured(), state.itemId(), state.since(),
					state.file(), state.fromEnvironment());
		}
	}

	record SettingsTestView(boolean ok, String message) {
	}
}
