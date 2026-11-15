package dev.financas.ledger.application.account;

import java.util.Collection;
import java.util.List;

import org.springframework.stereotype.Component;

import dev.financas.ledger.domain.account.Account;

/**
 * Caso de uso: listar as contas (e categorias), por posição, sempre uma página ou um conjunto pedido por id
 * (#558, etapa 8: ninguém lê o plano inteiro). Arquivadas ficam de fora das opções, mas continuam no histórico e nas
 * transações; a tela de cadastro as pede.
 */
@Component
public class ListAccountsUseCase {

	/** O teto de contas por pedido. */
	public static final int MAX_PAGE = 200;

	/** O teto de ids por pedido. */
	public static final int MAX_IDS = 100;

	private final AccountRepository accounts;

	public ListAccountsUseCase(AccountRepository accounts) {
		this.accounts = accounts;
	}

	/** Uma página das contas que passam no filtro. */
	public List<Account> list(AccountFilter filter, int offset, int limit) {
		if (offset < 0 || limit < 1 || limit > MAX_PAGE) {
			throw new IllegalArgumentException("A página tem de 1 a " + MAX_PAGE + " contas");
		}
		if (filter.ids() != null && filter.ids().size() > MAX_IDS) {
			throw new IllegalArgumentException("Peça até " + MAX_IDS + " contas por vez");
		}
		return accounts.findPage(filter, offset, limit);
	}

	/** As contas com estes ids, arquivadas inclusive, e as mães delas (para o rótulo "Lazer › Futebol"). */
	public List<Account> byIds(Collection<Long> ids) {
		if (ids.size() > MAX_IDS) {
			throw new IllegalArgumentException("Peça até " + MAX_IDS + " contas por vez");
		}
		return accounts.findWithParents(ids);
	}
}
