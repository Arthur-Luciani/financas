package dev.financas.ledger.application.account;

import java.util.ArrayList;
import java.util.List;

import org.springframework.stereotype.Component;

import dev.financas.ledger.application.account.AccountRepository.TreeRow;
import dev.financas.ledger.domain.account.Account;
import dev.financas.ledger.domain.account.AccountClass;

/**
 * Caso de uso: a tela Categorias, em páginas de linhas (#558, etapa 8). A árvore das ativas (cada mãe seguida das
 * filhas, por posição) e, depois dela, as arquivadas.
 */
@Component
public class AccountTreeUseCase {

	private final AccountRepository accounts;

	public AccountTreeUseCase(AccountRepository accounts) {
		this.accounts = accounts;
	}

	/**
	 * Uma linha da página.
	 *
	 * @param rank     o lugar entre as irmãs ativas (de zero); {@code -1} nas arquivadas
	 * @param siblings quantas irmãs ativas; zero nas arquivadas
	 */
	public record Row(Account account, int rank, int siblings) {
	}

	/** Uma página de linhas e o total delas (ativas e arquivadas). */
	public record Page(List<Row> rows, int total) {
	}

	public Page page(AccountClass klass, int offset, int limit) {
		if (klass != AccountClass.EXPENSE && klass != AccountClass.INCOME) {
			throw new IllegalArgumentException("Escolha despesa ou receita");
		}
		if (offset < 0 || limit < 1 || limit > ListAccountsUseCase.MAX_PAGE) {
			throw new IllegalArgumentException("A página tem de 1 a " + ListAccountsUseCase.MAX_PAGE + " linhas");
		}
		int active = accounts.countActiveTree(klass);
		int archived = accounts.countArchivedCategories(klass);
		List<Row> rows = new ArrayList<>();
		if (offset < active) {
			for (TreeRow row : accounts.findActiveTree(klass, offset, limit)) {
				rows.add(new Row(row.account(), row.rank(), row.siblings()));
			}
		}
		int room = limit - rows.size();
		if (room > 0 && archived > 0) {
			for (Account account : accounts.findArchivedCategories(klass, Math.max(0, offset - active), room)) {
				rows.add(new Row(account, -1, 0));
			}
		}
		return new Page(rows, active + archived);
	}
}
