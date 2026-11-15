package dev.financas.ledger.application.account;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import org.springframework.stereotype.Component;

import dev.financas.ledger.domain.account.Account;
import dev.financas.ledger.domain.account.AccountClass;

/**
 * Caso de uso: o que dá para escolher como contrapartida (#558, etapa 8), sob demanda: as categorias de topo de uma
 * classe, as filhas de umas mães, as suas contas, e a busca pelo caminho inteiro ("sau farm" acha Saúde › Farmácia).
 * Só as ativas e não encerradas. A busca é um filtro do que a pessoa digita (pedaços do texto, sem acento nem
 * caixa), não um palpite sobre dado.
 */
@Component
public class AccountOptionsUseCase {

	/** Quantas contas por lote na busca. */
	static final int LOT = 200;

	/** O teto de resultados da busca. */
	public static final int MAX_HITS = 50;

	private final AccountRepository accounts;

	public AccountOptionsUseCase(AccountRepository accounts) {
		this.accounts = accounts;
	}

	/** Uma categoria de topo e quantas filhas ativas ela tem. */
	public record Option(Account account, int children) {
	}

	/** Uma conta achada pela busca, com a mãe (nula nas de topo). */
	public record Hit(Account account, Account parent) {
	}

	/**
	 * O resultado da busca.
	 *
	 * @param exact o texto é o nome (ou o caminho) de uma conta que já existe: não se oferece criar
	 */
	public record Search(List<Hit> hits, boolean exact) {
	}

	/** As categorias de topo de uma classe (despesa ou receita), por posição. */
	public List<Option> tops(AccountClass klass) {
		if (klass != AccountClass.EXPENSE && klass != AccountClass.INCOME) {
			throw new IllegalArgumentException("Escolha despesa ou receita");
		}
		AccountFilter filter = AccountFilter.of(klass, false)
			.withType(dev.financas.ledger.domain.account.AccountType.CATEGORY)
			.withTopLevel(true)
			.onlyOpen();
		List<Account> tops = accounts.findPage(filter, 0, ListAccountsUseCase.MAX_PAGE);
		Map<Long, Integer> children = accounts.countActiveChildren(tops.stream().map(Account::id).toList());
		return tops.stream().map(top -> new Option(top, children.getOrDefault(top.id(), 0))).toList();
	}

	/** As filhas ativas destas mães, por posição. */
	public List<Account> children(List<Long> parentIds) {
		if (parentIds.size() > ListAccountsUseCase.MAX_IDS) {
			throw new IllegalArgumentException("Peça até " + ListAccountsUseCase.MAX_IDS + " mães por vez");
		}
		AccountFilter filter = AccountFilter.of(null, false)
			.withType(dev.financas.ledger.domain.account.AccountType.CATEGORY)
			.withParents(parentIds)
			.onlyOpen();
		// até 100 mães: as filhas delas podem passar de uma página, então lê página a página
		List<Account> all = new ArrayList<>();
		for (int offset = 0;; offset += ListAccountsUseCase.MAX_PAGE) {
			List<Account> page = accounts.findPage(filter, offset, ListAccountsUseCase.MAX_PAGE);
			all.addAll(page);
			if (page.size() < ListAccountsUseCase.MAX_PAGE) {
				return all;
			}
		}
	}

	/** As suas contas que dá para escolher (transferência, pagamento de fatura), por posição. */
	public List<Account> own() {
		return accounts.findPage(AccountFilter.of(null, false).onlyOpenChoices(), 0, ListAccountsUseCase.MAX_PAGE);
	}

	/**
	 * A busca pelo caminho inteiro nas categorias e nas suas contas, em lotes, na ordem do grupo principal
	 * ({@code mainClass}, despesa ou receita), do outro e das suas contas; até {@link #MAX_HITS}.
	 */
	public Search search(String text, AccountClass mainClass) {
		String query = normalize(text);
		if (query.isEmpty()) {
			return new Search(List.of(), false);
		}
		String[] tokens = query.split(" ");
		Map<Long, Account> parents = new HashMap<>();
		List<Hit> hits = new ArrayList<>();
		boolean exact = false;
		long after = 0;
		while (true) {
			List<Account> lot = accounts.findBatch(after, LOT);
			if (lot.isEmpty()) {
				break;
			}
			after = lot.get(lot.size() - 1).id();
			List<Long> missing = lot.stream()
				.map(Account::parentId)
				.filter(parent -> parent != null && !parents.containsKey(parent))
				.distinct()
				.toList();
			accounts.findByIds(missing).forEach(parent -> parents.put(parent.id(), parent));
			for (Account account : lot) {
				if (!choosable(account)) {
					continue;
				}
				// a categoria filha mostra a mãe; a conta sua (o devedor, filha de "A receber") vale pelo próprio nome
				Account parent = !account.isCategory() || account.parentId() == null ? null : parents.get(account.parentId());
				if (account.isCategory() && account.parentId() != null && (parent == null || !choosable(parent))) {
					continue;
				}
				String leaf = normalize(account.name());
				String path = parent == null ? leaf : normalize(parent.name()) + " " + leaf;
				if (leaf.equals(query) || path.equals(query)) {
					exact = true;
				}
				if (matches(tokens, path)) {
					hits.add(new Hit(account, parent));
				}
			}
			if (lot.size() < LOT) {
				break;
			}
		}
		hits.sort(Comparator.comparingInt((Hit hit) -> group(hit.account(), mainClass))
			.thenComparingInt(hit -> (hit.parent() == null ? hit.account() : hit.parent()).position())
			.thenComparingLong(hit -> (hit.parent() == null ? hit.account() : hit.parent()).id())
			.thenComparingInt(hit -> hit.parent() == null ? 0 : 1)
			.thenComparingInt(hit -> hit.account().position())
			.thenComparingLong(hit -> hit.account().id()));
		return new Search(hits.size() > MAX_HITS ? List.copyOf(hits.subList(0, MAX_HITS)) : List.copyOf(hits), exact);
	}

	/** O grupo da conta no seletor: o principal, o outro e as suas contas. */
	private static int group(Account account, AccountClass mainClass) {
		if (!account.isCategory()) {
			return 2;
		}
		return account.klass() == mainClass ? 0 : 1;
	}

	/** Categoria de despesa ou receita, ou conta sua que se escolhe: ativa e não encerrada. */
	private static boolean choosable(Account account) {
		if (account.archived() || account.closedOn() != null) {
			return false;
		}
		if (account.isCategory()) {
			return true;
		}
		return (account.klass() == AccountClass.ASSET || account.klass() == AccountClass.LIABILITY)
				&& !(account.type() == dev.financas.ledger.domain.account.AccountType.RECEIVABLE
						&& account.parentId() == null);
	}

	private static boolean matches(String[] tokens, String path) {
		for (String token : tokens) {
			if (!path.contains(token)) {
				return false;
			}
		}
		return true;
	}

	/** Maiúsculas, sem acento, sem pontuação: a forma com que as regras comparam texto. */
	static String normalize(String text) {
		return Normalizer.normalize(text == null ? "" : text, Normalizer.Form.NFD)
			.replaceAll("\\p{M}+", "")
			.toUpperCase(Locale.ROOT)
			.replaceAll("[^A-Z0-9]+", " ")
			.strip();
	}
}
