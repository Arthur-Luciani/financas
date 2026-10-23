package dev.financas.boot.application.access;

import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

/**
 * Por onde o Cofre abre fora deste PC: o endereço do {@code tailscale serve} (ADR-0025, item 6), que
 * a seção Abrir no celular do Sistema mostra em QR. Só um endereço HTTPS conta; o resto é "sem celular".
 */
@Component
public class GetAccessUseCase {

	private static final String HTTPS = "https://";

	private final AccessSettings settings;

	public GetAccessUseCase(AccessSettings settings) {
		this.settings = settings;
	}

	public Access get() {
		String url = settings.tailnetUrl()
			.map(String::strip)
			.filter(value -> value.startsWith(HTTPS) && value.length() > HTTPS.length())
			.orElse(null);
		return new Access(url);
	}

	/**
	 * O endereço de acesso pelo celular.
	 *
	 * @param tailnetUrl o endereço do celular, {@code null} sem o Tailscale
	 */
	public record Access(@Nullable String tailnetUrl) {
	}
}
