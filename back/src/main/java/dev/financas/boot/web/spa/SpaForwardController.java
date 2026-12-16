package dev.financas.boot.web.spa;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

/**
 * Fallback da SPA: as rotas do Angular ({@code /contas}, {@code /mes/2026-08},
 * {@code /revisar/2026-08/12}) caem no {@code index.html}, para F5 e link direto funcionarem. Não
 * pega {@code /api/**} (o lookahead), nem arquivo (segmento com ponto). Porte do
 * {@code SpaForwardController} do app antigo.
 */
@Controller
class SpaForwardController {

	@GetMapping({ "/{p1:(?!api$)[^.]*}", "/{p1:(?!api$)[^.]*}/{p2:[^.]*}", "/{p1:(?!api$)[^.]*}/{p2:[^.]*}/{p3:[^.]*}" })
	String forwardToSpa() {
		return "forward:/index.html";
	}
}
