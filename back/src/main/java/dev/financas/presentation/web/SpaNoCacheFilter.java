package dev.financas.presentation.web;

import java.io.IOException;

import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * Manda o {@code index.html} da SPA sempre com {@code Cache-Control: no-cache}.
 *
 * Sem isso, o navegador guarda o index.html por heuristica (so ha Last-Modified) e, depois
 * de um rebuild, continua abrindo {@code /}, {@code /importar} etc. com o JavaScript
 * antigo - uma tela nova so aparecia numa rota que nunca tinha sido aberta. Os arquivos
 * JS/CSS tem hash no nome (outputHashing do Angular), entao podem continuar em cache.
 *
 * Vale para {@code /}, {@code /index.html} e as rotas do Angular (segmentos sem ponto,
 * fora de {@code /api}), as mesmas que o {@link SpaForwardController} encaminha.
 */
@Component
class SpaNoCacheFilter extends OncePerRequestFilter {

	@Override
	protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
			throws ServletException, IOException {
		String path = request.getRequestURI();
		boolean isApi = path.equals("/api") || path.startsWith("/api/");
		boolean isAsset = path.lastIndexOf('.') > path.lastIndexOf('/');
		if (!isApi && (!isAsset || path.equals("/index.html"))) {
			response.setHeader("Cache-Control", "no-cache");
		}
		chain.doFilter(request, response);
	}
}
