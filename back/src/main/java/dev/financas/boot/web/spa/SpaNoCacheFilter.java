package dev.financas.boot.web.spa;

import java.io.IOException;

import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * O {@code index.html} da SPA sai sempre com {@code Cache-Control: no-cache}: sem isso, o navegador
 * o guarda por heurística e, depois de um build novo, abre o JavaScript velho. Os arquivos JS e CSS
 * têm hash no nome e continuam em cache. Vale para {@code /}, {@code /index.html} e as rotas que o
 * {@link SpaForwardController} encaminha. Porte do {@code SpaNoCacheFilter} do app antigo.
 */
@Component
class SpaNoCacheFilter extends OncePerRequestFilter {

	@Override
	protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
			throws ServletException, IOException {
		String path = request.getRequestURI();
		boolean api = path.equals("/api") || path.startsWith("/api/");
		boolean file = path.lastIndexOf('.') > path.lastIndexOf('/');
		if (!api && (!file || path.equals("/index.html"))) {
			response.setHeader("Cache-Control", "no-cache");
		}
		chain.doFilter(request, response);
	}
}
