package dev.financas.ledger.application.account;

import java.util.Collection;

import dev.financas.ledger.domain.account.AccountClass;
import dev.financas.ledger.domain.account.AccountType;

/**
 * O que se pede ao plano de contas (#558, etapa 8): nunca o plano inteiro, sempre por ids, por mãe, por classe ou
 * tipo, e uma página de cada vez. Campo nulo = sem esse filtro.
 *
 * @param klass           só desta classe
 * @param type            só deste tipo
 * @param includeArchived inclui as arquivadas
 * @param ids             só estas
 * @param parentIds       só as filhas destas
 * @param topLevel        verdadeiro = só as de topo; falso = só as filhas
 * @param tracked         só as acompanhadas (de um fato, inclusive as encerradas)
 * @param openChoices     as suas contas que dá para escolher: ativos e passivos abertos, sem a mãe "A receber"
 * @param open            só as não encerradas
 */
public record AccountFilter(AccountClass klass, AccountType type, boolean includeArchived, Collection<Long> ids,
		Collection<Long> parentIds, Boolean topLevel, boolean tracked, boolean openChoices, boolean open) {

	/** As contas, sem outro filtro. */
	public static AccountFilter of(AccountClass klass, boolean includeArchived) {
		return new AccountFilter(klass, null, includeArchived, null, null, null, false, false, false);
	}

	public AccountFilter withType(AccountType value) {
		return new AccountFilter(klass, value, includeArchived, ids, parentIds, topLevel, tracked, openChoices, open);
	}

	public AccountFilter withIds(Collection<Long> value) {
		return new AccountFilter(klass, type, includeArchived, value, parentIds, topLevel, tracked, openChoices, open);
	}

	public AccountFilter withParents(Collection<Long> value) {
		return new AccountFilter(klass, type, includeArchived, ids, value, topLevel, tracked, openChoices, open);
	}

	public AccountFilter withTopLevel(Boolean value) {
		return new AccountFilter(klass, type, includeArchived, ids, parentIds, value, tracked, openChoices, open);
	}

	public AccountFilter onlyTracked() {
		return new AccountFilter(klass, type, includeArchived, ids, parentIds, topLevel, true, openChoices, open);
	}

	public AccountFilter onlyOpenChoices() {
		return new AccountFilter(klass, type, includeArchived, ids, parentIds, topLevel, tracked, true, open);
	}

	public AccountFilter onlyOpen() {
		return new AccountFilter(klass, type, includeArchived, ids, parentIds, topLevel, tracked, openChoices, true);
	}
}
