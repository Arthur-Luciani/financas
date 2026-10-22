package dev.financas.ledger.application.account;

import java.util.List;

import org.springframework.stereotype.Component;

import dev.financas.ledger.domain.account.Account;
import dev.financas.ledger.domain.account.AccountClass;

/**
 * Caso de uso: listar as contas (e categorias), por posição. Arquivadas ficam de fora das opções,
 * mas continuam no histórico e nas transações; a tela de cadastro as pede.
 */
@Component
public class ListAccountsUseCase {

	private final AccountRepository accounts;

	public ListAccountsUseCase(AccountRepository accounts) {
		this.accounts = accounts;
	}

	/**
	 * Lista as contas do plano.
	 *
	 * @param klass           nula = todas as classes
	 * @param includeArchived inclui as arquivadas
	 */
	public List<Account> list(AccountClass klass, boolean includeArchived) {
		return accounts.findAll()
			.stream()
			.filter(account -> klass == null || account.klass() == klass)
			.filter(account -> includeArchived || !account.archived())
			.toList();
	}
}
