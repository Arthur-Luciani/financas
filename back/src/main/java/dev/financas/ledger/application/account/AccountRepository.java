package dev.financas.ledger.application.account;

import java.util.Collection;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.Optional;

import dev.financas.ledger.domain.account.Account;
import dev.financas.ledger.domain.account.AccountClass;
import dev.financas.ledger.domain.account.AccountType;
import dev.financas.ledger.domain.account.SystemAccount;

/** Port das contas do Livro (inclusive categorias e contas de sistema). */
public interface AccountRepository {

	/** Todas as contas, de todas as classes, inclusive arquivadas, por posição. */
	List<Account> findAll();

	/** Uma página das contas que passam no filtro, por posição (#558, etapa 8). */
	List<Account> findPage(AccountFilter filter, int offset, int limit);

	/** As contas com estes ids e as mães delas (as que não existem não vêm), por posição. */
	List<Account> findWithParents(Collection<Long> ids);

	/** Quantas filhas ativas (não arquivadas, não encerradas) cada mãe tem; sem filha, a mãe não vem. */
	java.util.Map<Long, Integer> countActiveChildren(Collection<Long> parentIds);

	/** Uma categoria da árvore da tela Categorias, com o lugar dela entre as irmãs ativas. */
	record TreeRow(Account account, int rank, int siblings) {
	}

	/**
	 * Uma página da árvore das categorias ativas de uma classe: cada mãe seguida das filhas, por posição.
	 *
	 * @param klass despesa ou receita
	 */
	List<TreeRow> findActiveTree(AccountClass klass, int offset, int limit);

	/** Quantas categorias ativas a árvore tem. */
	int countActiveTree(AccountClass klass);

	/** Uma página das categorias arquivadas de uma classe (mães e filhas, juntas), por posição. */
	List<Account> findArchivedCategories(AccountClass klass, int offset, int limit);

	/** Quantas categorias arquivadas a classe tem. */
	int countArchivedCategories(AccountClass klass);

	Optional<Account> findById(long id);

	/**
	 * A conta com esse id.
	 *
	 * @throws NoSuchElementException se não existe
	 */
	default Account findExisting(long id) {
		return findById(id).orElseThrow(() -> new NoSuchElementException("A conta " + id + " não existe"));
	}

	/**
	 * As candidatas a ter o mesmo nome (#558, etapa 6): as de mesmo comprimento, para o domínio comparar sem diferenciar
	 * caixa (o SQLite só dobra a caixa do ASCII).
	 */
	List<Account> findNameCandidates(String name);

	/** Os candidatos de todos os nomes numa consulta só: as contas com o comprimento de algum deles. */
	List<Account> findNameCandidates(Collection<String> names);

	/** As filhas da conta, por posição. */
	List<Account> findChildren(long parentId);

	/** Alguma conta tem esta como mãe? */
	boolean hasChildren(long id);

	/** As contas desta mãe (nulo: as de topo) e desta classe, por posição: as irmãs de quem nasce ou se move. */
	List<Account> findSiblings(Long parentId, AccountClass klass);

	/** A posição de uma conta nova entre as filhas de {@code parentId} (nulo: as de topo): depois da última. */
	int nextPosition(Long parentId);

	/** A conta de topo de um tipo (a mãe "A receber"), a primeira por posição; vazio se não há. */
	Optional<Account> findTopLevelOfType(AccountType type);

	/** As contas (que não são de sistema) destes tipos, inclusive as encerradas, por posição: as acompanhadas, por exemplo. */
	List<Account> findByTypes(Collection<AccountType> types);

	/** As filhas de um tipo, ativas ou não, por posição (os devedores do racha). */
	List<Account> findChildrenOfType(AccountType type);

	/** A conta de sistema, criada pela migração. */
	Account findSystem(SystemAccount code);

	/** As contas de sistema com estes códigos (uma por código, ADR-0014). */
	List<Account> findSystemAccounts(Collection<SystemAccount> codes);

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
