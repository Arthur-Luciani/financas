package dev.financas.boot.web.access;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import dev.financas.boot.application.access.GetAccessUseCase;
import dev.financas.boot.application.access.GetAccessUseCase.Access;

@RestController
@RequestMapping("/api/sistema/acesso")
class AccessController {

	private final GetAccessUseCase getAccess;

	AccessController(GetAccessUseCase getAccess) {
		this.getAccess = getAccess;
	}

	@GetMapping
	Access access() {
		return getAccess.get();
	}
}
