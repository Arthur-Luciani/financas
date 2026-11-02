package dev.financas.classification.web.order;

import java.util.Locale;

import org.jspecify.annotations.Nullable;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import dev.financas.classification.application.order.EmailSettingsStore;
import dev.financas.classification.application.order.EmailSettingsUseCase;
import dev.financas.classification.application.order.SettingsCheck;

/**
 * A configuração do Gmail e do modelo local pela tela Sistema (ADR-0044): ler, gravar e testar. A senha de app é só
 * de escrita: nenhuma resposta a traz. A gravação só aceita JSON, para um site aberto no navegador não gravar sem
 * preflight.
 */
@RestController
@RequestMapping("/api/orders/settings")
class OrderSettingsController {

	private final EmailSettingsUseCase settings;

	OrderSettingsController(EmailSettingsUseCase settings) {
		this.settings = settings;
	}

	@GetMapping
	OrderSettingsView get() {
		return OrderSettingsView.of(settings.state());
	}

	@PutMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
	OrderSettingsView put(@RequestBody OrderSettingsInput body) {
		return OrderSettingsView.of(settings.save(new EmailSettingsStore.Update(body.user(), body.appPassword(),
				body.since(), body.ignore(), body.ollama(), body.model())));
	}

	/** {@code item}: {@code gmail}, {@code ollama} ou {@code modelo}. Falha do teste não é erro da API: 200 com {@code ok=false}. */
	@PostMapping(path = "/test/{item}", consumes = MediaType.APPLICATION_JSON_VALUE)
	SettingsTestView test(@PathVariable String item) {
		EmailSettingsUseCase.Item parsed;
		try {
			parsed = EmailSettingsUseCase.Item.valueOf(item.toUpperCase(Locale.ROOT));
		}
		catch (IllegalArgumentException e) {
			throw new IllegalArgumentException("Item desconhecido: use gmail, ollama ou modelo");
		}
		SettingsCheck result = settings.test(parsed);
		return new SettingsTestView(result.ok(), result.message());
	}

	/** {@code null} mantém o gravado; {@code ""} apaga; a senha vazia ou ausente mantém. */
	record OrderSettingsInput(@Nullable String user, @Nullable String appPassword, @Nullable String since,
			@Nullable String ignore, @Nullable String ollama, @Nullable String model) {

		@Override
		public String toString() {
			return "OrderSettingsInput[user=" + user + ", appPassword=***]";
		}
	}

	/** O estado sem a senha: {@code passwordConfigured} diz só se há uma. */
	record OrderSettingsView(String user, boolean passwordConfigured, String since, String ignore, String ollama,
			String model, String file) {

		static OrderSettingsView of(EmailSettingsStore.State state) {
			return new OrderSettingsView(state.user(), state.passwordConfigured(), state.since(), state.ignore(),
					state.ollama(), state.model(), state.file());
		}
	}

	record SettingsTestView(boolean ok, String message) {
	}
}
