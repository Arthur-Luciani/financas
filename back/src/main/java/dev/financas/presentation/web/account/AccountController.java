package dev.financas.presentation.web.account;

import java.util.List;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import dev.financas.application.account.GetAccountUseCase;

/**
 * Adapter HTTP da tela Conta: saldo segundo o ultimo extrato, o saldo de cada dia, o livro
 * mes a mes e os movimentos de destaque. Uma entrada por conta.
 */
@RestController
public class AccountController {

	private final GetAccountUseCase getAccountUseCase;

	public AccountController(GetAccountUseCase getAccountUseCase) {
		this.getAccountUseCase = getAccountUseCase;
	}

	@GetMapping("/api/account")
	public List<GetAccountUseCase.Account> accounts() {
		return getAccountUseCase.execute();
	}
}
