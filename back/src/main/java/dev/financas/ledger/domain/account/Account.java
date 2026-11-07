package dev.financas.ledger.domain.account;

import java.time.LocalDate;
import java.util.Objects;

/**
 * Uma conta do Livro (ADR-0014, item 2): conta bancária, cartão, categoria de gasto ou de receita,
 * ou conta do sistema. Na interface, contas de despesa e receita se chamam "categorias".
 *
 * Hierarquia em dois níveis (ADR-0003): a filha tem a classe e o tipo da mãe. Imutável: as
 * mudanças devolvem uma nova instância. Regras de conjunto (nomes únicos, arquivar a mãe com as
 * filhas) ficam no {@link ChartOfAccounts}.
 *
 * @param id       nulo enquanto não persistida
 * @param position ordem entre as irmãs
 * @param archived some das opções, mas continua no histórico
 * @param system   o código, se for conta de sistema; nulo nas demais
 * @param openedOn abertura (contas acompanhadas); nula se não se sabe
 * @param closedOn encerramento: nenhum lançamento depois desta data
 * @param details  o que é do tipo (conta bancária); nulo em categorias e contas de sistema
 */
public record Account(Long id, String name, AccountClass klass, AccountType type, Long parentId, int position,
		boolean archived, SystemAccount system, LocalDate openedOn, LocalDate closedOn, AccountDetails details) {

	public static final int MAX_NAME_LENGTH = 40;

	public Account {
		name = normalizeName(name);
		Objects.requireNonNull(klass, "klass must not be null");
		Objects.requireNonNull(type, "type must not be null");
		if (!type.allows(klass)) {
			throw new IllegalArgumentException("Uma conta do tipo " + type.label() + " não pode ser de " + klass.label());
		}
		if (system != null && (system.type() != type || system.klass() != klass || parentId != null)) {
			throw new IllegalArgumentException("\"" + system.label() + "\" é uma conta de sistema de forma fixa");
		}
		if (position < 0) {
			throw new IllegalArgumentException("Posição negativa");
		}
		if (openedOn != null && closedOn != null && closedOn.isBefore(openedOn)) {
			throw new IllegalArgumentException("A conta não pode ser encerrada antes de ser aberta");
		}
		if (details != null && (type == AccountType.CATEGORY || type == AccountType.SYSTEM)) {
			throw new IllegalArgumentException("Categorias e contas de sistema não têm detalhes");
		}
	}

	/** Nova categoria de topo: conta de despesa (gasto) ou de receita. */
	public static Account category(String name, AccountClass klass, int position) {
		return new Account(null, name, klass, AccountType.CATEGORY, null, position, false, null, null, null, null);
	}

	/** A mãe "A receber" (ADR-0048), de topo; as filhas, uma por devedor, saem do {@link #childOf}. */
	public static Account receivable(String name, int position) {
		return new Account(null, name, AccountClass.ASSET, AccountType.RECEIVABLE, null, position, false, null, null,
				null, null);
	}

	/** Nova conta sua (bancária, cartão, investimento…), com a classe do tipo. */
	public static Account tracked(String name, AccountType type, AccountDetails details, LocalDate openedOn,
			int position) {
		if (type == AccountType.CATEGORY || type == AccountType.SYSTEM || type == AccountType.RECEIVABLE) {
			throw new IllegalArgumentException("Uma conta do tipo " + type.label() + " não é uma conta sua");
		}
		return new Account(null, name, type.singleClass(), type, null, position, false, null, openedOn, null, details);
	}

	/** A conta de sistema, com o nome e a forma fixos. */
	// A posição é a ordem de declaração em SystemAccount, de propósito.
	@SuppressWarnings("EnumOrdinal")
	public static Account system(SystemAccount code) {
		return new Account(null, code.label(), code.klass(), code.type(), null, code.ordinal(), false, code, null, null,
				null);
	}

	/** Nova filha de {@code parent}, com a classe e o tipo dela. */
	public static Account childOf(Account parent, String name, int position) {
		if (parent.id() == null) {
			throw new IllegalArgumentException("A conta mãe ainda não foi gravada");
		}
		if (!parent.isTopLevel()) {
			throw new IllegalArgumentException("Só uma conta principal pode ter subcontas (dois níveis)");
		}
		if (parent.system() != null) {
			throw new IllegalArgumentException("\"" + parent.name() + "\" é usada pelo sistema e não tem subcontas");
		}
		if (parent.archived()) {
			throw new IllegalStateException("\"" + parent.name() + "\" está arquivada");
		}
		return new Account(null, name, parent.klass(), parent.type(), parent.id(), position, false, null, null, null,
				null);
	}

	public boolean isTopLevel() {
		return parentId == null;
	}

	public boolean isSystem(SystemAccount code) {
		return system == code;
	}

	/**
	 * Garante que esta é a conta de sistema {@code code}.
	 *
	 * @throws IllegalArgumentException se for outra conta
	 */
	public void requireSystem(SystemAccount code) {
		if (system != code) {
			throw new IllegalArgumentException("Esperada a conta \"" + code.label() + "\"");
		}
	}

	/** Contas de despesa e de receita: na interface, "categoria". */
	public boolean isCategory() {
		return type == AccountType.CATEGORY;
	}

	/** O lançamento nesta data cabe na conta (não é depois do encerramento)? */
	public boolean acceptsEntryOn(LocalDate date) {
		return closedOn == null || !date.isAfter(closedOn);
	}

	public AccountRef ref() {
		if (id == null) {
			throw new IllegalStateException("A conta \"" + name + "\" ainda não foi gravada");
		}
		return new AccountRef(id, klass, type, system);
	}

	public Account rename(String newName) {
		if (system != null) {
			throw new IllegalStateException("\"" + name + "\" é usada pelo sistema e não pode ser renomeada");
		}
		return new Account(id, newName, klass, type, parentId, position, archived, system, openedOn, closedOn, details);
	}

	public Account withPosition(int newPosition) {
		return new Account(id, name, klass, type, parentId, newPosition, archived, system, openedOn, closedOn, details);
	}

	public Account archive() {
		if (system != null) {
			throw new IllegalStateException("\"" + name + "\" é usada pelo sistema e não pode ser arquivada");
		}
		return new Account(id, name, klass, type, parentId, position, true, system, openedOn, closedOn, details);
	}

	public Account restore() {
		return new Account(id, name, klass, type, parentId, position, false, system, openedOn, closedOn, details);
	}

	/** Encerra a conta: nenhum lançamento depois de {@code on}. Categoria se arquiva, não se encerra. */
	public Account close(LocalDate on) {
		Objects.requireNonNull(on, "on must not be null");
		if (system != null || isCategory()) {
			throw new IllegalStateException("\"" + name + "\" não é uma conta que se encerra");
		}
		return new Account(id, name, klass, type, parentId, position, archived, system, openedOn, on, details);
	}

	/** O nome como fica gravado: sem espaços nas pontas, os de dentro colapsados. */
	public static String normalizeName(String name) {
		Objects.requireNonNull(name, "name must not be null");
		String trimmed = name.strip().replaceAll("\\s+", " ");
		if (trimmed.isEmpty()) {
			throw new IllegalArgumentException("O nome não pode ficar vazio");
		}
		if (trimmed.length() > MAX_NAME_LENGTH) {
			throw new IllegalArgumentException("Nome com no máximo " + MAX_NAME_LENGTH + " caracteres");
		}
		return trimmed;
	}
}
