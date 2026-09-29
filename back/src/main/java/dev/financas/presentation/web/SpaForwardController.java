package dev.financas.presentation.web;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

/**
 * Fallback de SPA: reencaminha as rotas do Angular ({@code /revisar}, {@code /mes/2026-08}
 * ...) para o {@code index.html}, para F5 e links diretos funcionarem. Nao intercepta
 * {@code /api/**} (lookahead) nem arquivos estaticos (segmentos sem ponto). Mesmo desenho
 * do drum-coach.
 */
@Controller
public class SpaForwardController {

	@GetMapping(value = { "/{p1:(?!api$)[^.]*}", "/{p1:(?!api$)[^.]*}/{p2:[^.]*}",
			"/{p1:(?!api$)[^.]*}/{p2:[^.]*}/{p3:[^.]*}" })
	public String forwardToSpa() {
		return "forward:/index.html";
	}
}
