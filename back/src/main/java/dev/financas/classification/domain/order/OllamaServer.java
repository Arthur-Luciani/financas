package dev.financas.classification.domain.order;

import java.time.Duration;
import java.time.Instant;

import org.jspecify.annotations.Nullable;

/**
 * O servidor do Ollama como o Cofre o enxerga (ADR-0054): se responde (medido pelo serviço), o que a bandeja contou na
 * última consulta e o pedido de ligar que a pessoa fez e que a bandeja ainda não confirmou ter atendido. O estado é
 * derivado desses fatos e do relógio, nunca guardado.
 *
 * @param running          o Ollama respondeu no endereço configurado
 * @param tray             a última consulta da bandeja; nulo se nunca falou
 * @param startRequestedAt quando a pessoa pediu para ligar e a bandeja ainda não confirmou que subiu o servidor; nulo se não há pedido
 */
public record OllamaServer(boolean running, @Nullable TrayReport tray, @Nullable Instant startRequestedAt) {

	/** Quanto tempo a fala da bandeja vale: ela consulta a cada 5 s, então 30 s sem notícia é bandeja fora. */
	public static final Duration TRAY_FRESH = Duration.ofSeconds(30);

	/** Quanto tempo o pedido de ligar espera a bandeja atendê-lo. */
	public static final Duration REQUEST_TTL = Duration.ofSeconds(90);

	public OllamaStatus status(Instant now) {
		if (running) {
			return OllamaStatus.RUNNING;
		}
		TrayReport report = tray;
		if (report == null || now.isAfter(report.at().plus(TRAY_FRESH))) {
			return OllamaStatus.NO_TRAY;
		}
		if (!report.installed()) {
			return OllamaStatus.NOT_INSTALLED;
		}
		return startPending(now) || report.launching() ? OllamaStatus.STARTING : OllamaStatus.STOPPED;
	}

	/** A pessoa pode pedir para ligar agora: está fora, instalado, com a bandeja no ar e sem nada subindo. */
	public boolean canRequestStart(Instant now) {
		return status(now) == OllamaStatus.STOPPED;
	}

	/** Há um pedido de ligar esperando a bandeja (e o servidor ainda não respondeu). Vale até ela confirmar o lançamento. */
	public boolean startPending(Instant now) {
		Instant requested = startRequestedAt;
		return !running && requested != null && now.isBefore(requested.plus(REQUEST_TTL));
	}

	/** O mesmo servidor com o pedido de ligar feito agora. */
	public OllamaServer requested(Instant now) {
		return new OllamaServer(running, tray, now);
	}

	/** O mesmo servidor depois de a bandeja confirmar que subiu o servidor: o pedido foi atendido. */
	public OllamaServer launched() {
		return new OllamaServer(running, tray, null);
	}

	/**
	 * O mesmo servidor com o que a bandeja acabou de contar e o que o serviço mediu. Se o Ollama responde, o pedido
	 * acabou (foi atendido, ou ele subiu por outro caminho): não fica armado para uma queda logo depois.
	 */
	public OllamaServer observed(boolean nowRunning, @Nullable TrayReport report) {
		return new OllamaServer(nowRunning, report == null ? tray : report, nowRunning ? null : startRequestedAt);
	}
}
