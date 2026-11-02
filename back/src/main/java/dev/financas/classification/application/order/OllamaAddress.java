package dev.financas.classification.application.order;

import java.net.URI;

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

	/** O endereço com o esquema ({@code localhost:11434} vira {@code http://localhost:11434}). */
	public static String withScheme(String address) {
		String stripped = address.strip();
		return stripped.contains("://") ? stripped : "http://" + stripped;
	}
}
