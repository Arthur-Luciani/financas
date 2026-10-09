package dev.financas.ledger.domain.account;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

/**
 * O plano de contas: as regras que dependem do conjunto (nomes únicos, arquivar a mãe com as
 * filhas, restaurar a filha só com a mãe ativa, posição entre irmãs). Recebe a lista de contas e
 * diz o que muda; quem grava é o caso de uso.
 */
public final class ChartOfAccounts {

	private final List<Account> accounts;

	public ChartOfAccounts(List<Account> accounts) {
		this.accounts = List.copyOf(accounts);
	}

	public List<Account> accounts() {
		return accounts;
	}

	/**
	 * O mesmo plano, com {@code changed} no lugar da conta de mesmo id; acrescentada se ainda não
	 * foi gravada ou se o id não está no plano.
	 */
	public ChartOfAccounts with(Account changed) {
		List<Account> next = new ArrayList<>();
		boolean replaced = false;
		for (Account account : accounts) {
			if (changed.id() != null && changed.id().equals(account.id())) {
				next.add(changed);
				replaced = true;
			}
			else {
				next.add(account);
			}
		}
		if (!replaced) {
			next.add(changed);
		}
		return new ChartOfAccounts(next);
	}

	public Account find(long id) {
		return accounts.stream()
			.filter(account -> Objects.equals(account.id(), id))
			.findFirst()
			.orElseThrow(() -> new IllegalArgumentException("Conta " + id + " não encontrada"));
	}

	/**
	 * Nomes são únicos entre todas as contas, de todas as classes e inclusive arquivadas, sem
	 * diferenciar caixa: uma categoria não pode ter o nome de uma conta.
	 *
	 * @param ignoreId a conta que pode ter o nome (a própria, ao renomear); nulo ao criar
	 * @throws IllegalStateException se outra conta já tem esse nome
	 */
	public void ensureNameAvailable(String name, Long ignoreId) {
		String wanted = key(Account.normalizeName(name));
		for (Account account : accounts) {
			boolean itself = ignoreId != null && ignoreId.equals(account.id());
			if (!itself && key(account.name()).equals(wanted)) {
				throw new IllegalStateException("Já existe uma " + (account.isCategory() ? "categoria" : "conta")
						+ " chamada \"" + account.name() + "\"" + (account.archived() ? " (arquivada)" : ""));
			}
		}
	}

	/** Arquiva a conta e as filhas ativas; devolve as que mudaram, a mãe primeiro. */
	public List<Account> archive(long id) {
		Account account = find(id);
		List<Account> changed = new ArrayList<>();
		changed.add(account.archive());
		for (Account child : accounts) {
			if (Objects.equals(child.parentId(), account.id()) && !child.archived()) {
				changed.add(child.archive());
			}
		}
		return changed;
	}

	/** Restaura a conta; a filha só volta com a mãe ativa. As filhas da mãe não voltam junto. */
	public Account restore(long id) {
		Account account = find(id);
		if (!account.isTopLevel()) {
			Account parent = find(account.parentId());
			if (parent.archived()) {
				throw new IllegalStateException("Restaure \"" + parent.name() + "\" antes de \"" + account.name() + "\"");
			}
		}
		return account.restore();
	}

	/** A posição de uma conta nova entre as filhas de {@code parentId} (nulo: as do topo). */
	public int nextPosition(Long parentId) {
		return accounts.stream()
			.filter(account -> Objects.equals(account.parentId(), parentId))
			.mapToInt(Account::position)
			.max()
			.orElse(-1) + 1;
	}

	private static String key(String name) {
		return name.toLowerCase(Locale.ROOT);
	}
}
