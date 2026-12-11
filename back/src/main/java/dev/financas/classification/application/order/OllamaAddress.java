package dev.financas.classification.application.order;

import java.net.URI;
import java.util.Optional;

/** O endereço do Ollama só vale na própria máquina: o texto do email nunca sai do PC (ADR-0044, item 1). */
public final class OllamaAddress {

	private OllamaAddress() {
	}

	/** O endereço é da própria máquina ({@code localhost}, {@code 127.0.0.1} ou {@code ::1}) e é http(s)? */
	public static boolean isLocal(String address) {
		try {
			URI uri = URI.create(withScheme(address));
			String scheme = uri.getScheme();
			String host = uri.getHost();
			return host != null && ("http".equals(scheme) || "https".equals(scheme))
					&& (host.equalsIgnoreCase("localhost") || host.equals("127.0.0.1") || host.equals("[::1]")
							|| host.equals("::1"));
		}
		catch (IllegalArgumentException e) {
			return false;
		}
	}

	/**
	 * O {@code host:porta} do endereço, que a bandeja passa ao programa que sobe (ADR-0054): a porta do endereço, ou a
	 * do esquema quando ele não diz ({@code http://localhost} é a 80). Vazio se o endereço não é da própria máquina:
	 * a bandeja nunca recebe um endereço de fora (ADR-0044, item 1).
	 */
	public static Optional<String> hostAndPort(String address) {
		if (!isLocal(address)) {
			return Optional.empty();
		}
		URI uri = URI.create(withScheme(address));
		String host = uri.getHost(); // o IPv6 já vem entre colchetes: [::1]
		int port = uri.getPort() != -1 ? uri.getPort() : "https".equals(uri.getScheme()) ? 443 : 80;
		return Optional.of(host + ":" + port);
	}

	/** O endereço com o esquema ({@code localhost:11434} vira {@code http://localhost:11434}). */
	public static String withScheme(String address) {
		String stripped = address.strip();
		return stripped.contains("://") ? stripped : "http://" + stripped;
	}
}
