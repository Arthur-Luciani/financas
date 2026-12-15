package dev.financas.boot.web.spa;

import java.io.IOException;
import java.util.Set;

import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * O {@code index.html} da SPA sai sempre com {@code Cache-Control: no-cache}: sem isso, o navegador
 * o guarda por heurística e, depois de um build novo, abre o JavaScript velho. Os arquivos JS e CSS
 * têm hash no nome e continuam em cache. Vale para {@code /}, {@code /index.html}, as rotas que o
 * {@link SpaForwardController} encaminha e os arquivos do app instalável sem hash no nome (o service
 * worker, o índice dele e o manifest; ADR-0023, item 1). A API sai com {@code no-store}: o celular não
 * guarda dado nenhum, nem no cache do navegador. Porte do {@code SpaNoCacheFilter} do app antigo.
 */
@Component
class SpaNoCacheFilter extends OncePerRequestFilter {

	/** Os arquivos da casca instalável que mudam a cada versão sem mudar de nome. */
	private static final Set<String> SHELL_FILES = Set.of("/index.html", "/ngsw-worker.js", "/ngsw.json",
			"/safety-worker.js", "/manifest.webmanifest");

	@Override
	protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
			throws ServletException, IOException {
		String path = request.getRequestURI();
		boolean api = path.equals("/api") || path.startsWith("/api/");
		boolean file = path.lastIndexOf('.') > path.lastIndexOf('/');
		if (api) {
			response.setHeader("Cache-Control", "no-store");
		}
		else if (!file || SHELL_FILES.contains(path)) {
			response.setHeader("Cache-Control", "no-cache");
		}
		chain.doFilter(request, response);
	}
}
