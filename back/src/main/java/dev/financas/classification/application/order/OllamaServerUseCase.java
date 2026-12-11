package dev.financas.classification.application.order;

import java.time.Clock;
import java.time.Instant;

import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import dev.financas.classification.domain.order.OllamaServer;
import dev.financas.classification.domain.order.OllamaStatus;
import dev.financas.classification.domain.order.TrayReport;

/**
 * Ligar o servidor do Ollama (ADR-0054): o estado para a tela Sistema, o pedido de ligar e a opção de ligar sozinho. O
 * serviço roda como {@code NT SERVICE\cofre}: não vê os modelos do perfil nem abre processo na sessão de ninguém, então
 * quem liga é a bandeja do Cofre, que consulta {@link #report} a cada poucos segundos e recebe o que fazer. O pedido
 * de ligar é entregue em toda consulta até a bandeja contar que subiu o servidor (uma resposta perdida não perde o
 * pedido), e ela não sobe o servidor duas vezes. O estado (a última fala da bandeja e o pedido) fica na memória: se o
 * serviço reinicia, a bandeja fala de novo em segundos.
 * A resposta traz também o {@code host:porta} do endereço de Sistema, para o servidor que a bandeja sobe escutar onde o
 * Cofre procura (o manifesto diz por qual variável do ambiente o programa o recebe).
 * Quando o Ollama passa de fora para no ar, as buscas do pedido que esperavam por ele são retomadas na hora
 * ({@link OrderSearchWaits#sourceIsBack}), sem esperar o recuo.
 */
@Component
public class OllamaServerUseCase {

	private static final Logger log = LoggerFactory.getLogger(OllamaServerUseCase.class);

	private final OrderModel model;

	private final OllamaStartup startup;

	private final OrderSearchWaits waits;

	private final EmailSettingsStore settings;

	private final Clock clock;

	private OllamaServer server = new OllamaServer(false, null, null);

	private boolean wasRunning;

	public OllamaServerUseCase(OrderModel model, OllamaStartup startup, OrderSearchWaits waits,
			EmailSettingsStore settings, Clock clock) {
		this.model = model;
		this.startup = startup;
		this.waits = waits;
		this.settings = settings;
		this.clock = clock;
	}

	/** O que a tela mostra: o estado e se a opção de ligar sozinho está ligada. */
	public View state() {
		boolean running = model.checkServer().ok();
		View view;
		boolean back;
		synchronized (this) {
			back = observe(running, null);
			view = view();
		}
		resumeIf(back);
		return view;
	}

	/**
	 * Pede para a bandeja ligar o servidor: ela vê o pedido na próxima consulta (até uns 5 s). Sem fazer nada se já
	 * responde ou já está subindo.
	 *
	 * @throws IllegalStateException se não dá para ligar agora (Ollama não instalado, bandeja fora do ar) ou na demonstração
	 */
	public View requestStart() {
		startup.ensureChangeable();
		boolean running = model.checkServer().ok();
		View view = null;
		String refusal = null;
		boolean back;
		synchronized (this) {
			back = observe(running, null);
			Instant now = clock.instant();
			OllamaStatus status = server.status(now);
			if (status == OllamaStatus.NOT_INSTALLED) {
				refusal = "O Ollama não está instalado neste PC: instale-o pelo site oficial";
			}
			else if (status == OllamaStatus.NO_TRAY) {
				refusal = "Não dá para ligar o Ollama agora: a bandeja do Cofre não está no ar (é ela quem liga, e só com alguém entrado no Windows)";
			}
			else {
				if (server.canRequestStart(now)) {
					server = server.requested(now);
				}
				view = view();
			}
		}
		resumeIf(back);
		if (view == null) {
			throw new IllegalStateException(refusal);
		}
		return view;
	}

	/** Liga ou desliga a opção de ligar o Ollama quando o PC ligar. */
	public View saveOnLogin(boolean enabled) {
		startup.ensureChangeable();
		startup.saveOnLogin(enabled);
		return state();
	}

	/**
	 * A consulta da bandeja (a cada poucos segundos): ela conta se achou o programa e se está subindo o servidor, e
	 * recebe se ele responde, se há pedido de ligar (entregue até ela contar que subiu o servidor) e se deve ligá-lo ao
	 * entrar no Windows, com o {@code host:porta} em que o servidor tem de subir para responder no endereço de Sistema.
	 */
	public TrayAnswer report(boolean installed, boolean launching) {
		boolean running = model.checkServer().ok();
		String address = address(); // lê o arquivo: fora do bloqueio, como a medida do servidor
		TrayAnswer answer;
		boolean back;
		synchronized (this) {
			Instant now = clock.instant();
			back = observe(running, new TrayReport(installed, launching, now));
			boolean pending = server.startPending(now) && !launching;
			if (launching) {
				server = server.launched();
			}
			answer = new TrayAnswer(running, pending, startup.onLogin(), address);
		}
		resumeIf(back);
		return answer;
	}

	/** Guarda o que foi medido (e o que a bandeja contou); verdadeiro se o Ollama acabou de voltar. */
	private boolean observe(boolean running, @Nullable TrayReport report) {
		server = server.observed(running, report);
		boolean back = running && !wasRunning;
		wasRunning = running;
		return back;
	}

	/** O {@code host:porta} do endereço configurado; só da própria máquina (a bandeja nunca recebe outro). */
	private @Nullable String address() {
		return OllamaAddress.hostAndPort(settings.state().ollama()).orElse(null);
	}

	private View view() {
		return new View(server.status(clock.instant()), startup.onLogin());
	}

	private void resumeIf(boolean back) {
		if (!back) {
			return;
		}
		try {
			waits.sourceIsBack();
		}
		catch (RuntimeException e) {
			log.warn("Não foi possível retomar as buscas que esperavam o Ollama: {}", e.toString());
		}
	}

	/** O estado do Ollama e a opção de ligar sozinho, para a tela. */
	public record View(OllamaStatus status, boolean startOnLogin) {
	}

	/**
	 * A resposta à bandeja.
	 *
	 * @param running        o Ollama responde: ela não liga nada
	 * @param startRequested a pessoa pediu para ligar agora e a bandeja ainda não contou que subiu o servidor
	 * @param startOnLogin   a opção de ligar quando o PC ligar está ligada
	 * @param address        o {@code host:porta} do endereço configurado em Sistema, onde o servidor que a bandeja sobe
	 *                       tem de escutar; sempre da própria máquina (ADR-0044, item 1)
	 */
	public record TrayAnswer(boolean running, boolean startRequested, boolean startOnLogin, @Nullable String address) {
	}
}
