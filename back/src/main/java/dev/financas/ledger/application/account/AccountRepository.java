package dev.financas.ledger.application.account;

import java.util.Collection;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.Optional;

import dev.financas.ledger.domain.account.Account;
import dev.financas.ledger.domain.account.SystemAccount;

/** Port das contas do Livro (inclusive categorias e contas de sistema). */
public interface AccountRepository {

	/** Todas as contas, de todas as classes, inclusive arquivadas, por posição. */
	List<Account> findAll();

	Optional<Account> findById(long id);

	/**
	 * A conta com esse id.
	 *
	 * @throws NoSuchElementException se não existe
	 */
	default Account findExisting(long id) {
		return findById(id).orElseThrow(() -> new NoSuchElementException("A conta " + id + " não existe"));
	}

	/** A conta de sistema, criada pela migração. */
	Account findSystem(SystemAccount code);

	/** As contas de sistema (uma por código, ADR-0014). */
	List<Account> findSystemAccounts();

	/** As contas com estes ids (as que não existem não vêm). */
	List<Account> findByIds(Collection<Long> ids);

	/**
	 * Um lote de quem passa por todas (#558, etapa 5): as contas de id maior que {@code afterId}, por id, até
	 * {@code limit}; o próximo lote começa depois do maior id deste.
	 */
	List<Account> findBatch(long afterId, int limit);

	/**
	 * Grava a conta: sem id, cria; com id, atualiza (ou recria com esse id, ao desfazer). Classe,
	 * tipo, mãe e código de sistema não mudam depois de criada.
	 *
	 * @return a conta como ficou gravada
	 */
	Account save(Account account);

	/** Apaga a conta (só o desfazer de uma criação faz isso). */
	void delete(long id);
}
