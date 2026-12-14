package dev.financas.boot.web.host;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import dev.financas.boot.web.ApiErrorHandler.ApiError;
import dev.financas.boot.web.ApiErrorHandler.ErrorCode;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import tools.jackson.databind.json.JsonMapper;

/**
 * Contra DNS rebinding (ADR-0025, item 9): o Cofre escuta só em 127.0.0.1, mas um site pode
 * apontar o próprio nome para 127.0.0.1 e ler a API pelo navegador do usuário. O nome que o
 * navegador manda no {@code Host} denuncia: fora da lista do {@link HostProperties}, 403 no
 * formato de erro da API, para a SPA e para {@code /api}.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
@EnableConfigurationProperties(HostProperties.class)
class HostFilter extends OncePerRequestFilter {

	private static final String MESSAGE = "Endereço não permitido: abra o Cofre por localhost ou pelo Tailscale";

	private final HostProperties hosts;

	private final byte[] refusal;

	HostFilter(HostProperties hosts, JsonMapper json) {
		this.hosts = hosts;
		this.refusal = json.writeValueAsString(new ApiError(ErrorCode.HOST_NOT_ALLOWED, MESSAGE))
			.getBytes(StandardCharsets.UTF_8);
	}

	@Override
	protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
			throws ServletException, IOException {
		if (hosts.allows(request.getServerName())) {
			chain.doFilter(request, response);
			return;
		}
		response.setStatus(HttpStatus.FORBIDDEN.value());
		// a recusa também não fica em cache nenhum (como a API, no SpaNoCacheFilter)
		response.setHeader("Cache-Control", "no-store");
		response.setContentType(MediaType.APPLICATION_JSON_VALUE);
		response.setContentLength(refusal.length);
		response.getOutputStream().write(refusal);
	}
}
