package dev.financas.classification.web.order;

import org.jspecify.annotations.Nullable;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import dev.financas.classification.application.order.OllamaServerUseCase;
import dev.financas.classification.application.order.OllamaServerUseCase.TrayAnswer;
import dev.financas.classification.application.order.OllamaServerUseCase.View;
import dev.financas.classification.domain.order.OllamaStatus;

/**
 * O servidor do Ollama pela tela Sistema e pela bandeja (ADR-0054): o estado, o pedido de ligar, a opção de ligar
 * quando o PC ligar e a consulta que a bandeja faz a cada poucos segundos. Só JSON nas gravações, como a configuração.
 */
@RestController
@RequestMapping("/api/orders/ollama")
class OllamaController {

	private final OllamaServerUseCase ollama;

	OllamaController(OllamaServerUseCase ollama) {
		this.ollama = ollama;
	}

	@GetMapping
	OllamaView get() {
		return OllamaView.of(ollama.state());
	}

	/** Pede para a bandeja ligar o servidor; 409 se não dá agora (não instalado, bandeja fora) e na demonstração. */
	@PostMapping(path = "/start", consumes = MediaType.APPLICATION_JSON_VALUE)
	OllamaView start() {
		return OllamaView.of(ollama.requestStart());
	}

	/** Liga ou desliga "Ligar o Ollama quando o PC ligar". */
	@PutMapping(path = "/startup", consumes = MediaType.APPLICATION_JSON_VALUE)
	OllamaView startup(@RequestBody OllamaStartupInput body) {
		Boolean enabled = body.onLogin();
		if (enabled == null) {
			throw new IllegalArgumentException("Informe se o Ollama liga quando o PC ligar");
		}
		return OllamaView.of(ollama.saveOnLogin(enabled));
	}

	/** A consulta da bandeja do Cofre: conta o que viu e recebe o que fazer. */
	@PostMapping(path = "/tray", consumes = MediaType.APPLICATION_JSON_VALUE)
	OllamaTrayView tray(@RequestBody OllamaTrayInput body) {
		return OllamaTrayView.of(ollama.report(Boolean.TRUE.equals(body.installed()), Boolean.TRUE.equals(body.launching())));
	}

	record OllamaStartupInput(@Nullable Boolean onLogin) {
	}

	/** O que a bandeja conta: se achou o programa do Ollama e se acabou de subir o servidor. */
	record OllamaTrayInput(@Nullable Boolean installed, @Nullable Boolean launching) {
	}

	record OllamaView(OllamaStatus status, boolean startOnLogin) {

		static OllamaView of(View view) {
			return new OllamaView(view.status(), view.startOnLogin());
		}
	}

	/**
	 * O que a bandeja recebe: o Ollama responde, há pedido de ligar agora, a opção de ligar ao entrar no Windows e o
	 * {@code host:porta} do endereço de Sistema (da própria máquina) em que o servidor tem de escutar.
	 */
	record OllamaTrayView(boolean running, boolean startRequested, boolean startOnLogin, @Nullable String address) {

		static OllamaTrayView of(TrayAnswer answer) {
			return new OllamaTrayView(answer.running(), answer.startRequested(), answer.startOnLogin(), answer.address());
		}
	}
}
