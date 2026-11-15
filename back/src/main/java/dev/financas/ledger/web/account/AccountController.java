package dev.financas.ledger.web.account;

import java.time.LocalDate;
import java.util.List;

import org.jspecify.annotations.Nullable;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import dev.financas.history.application.Recorded;
import dev.financas.ledger.application.account.AccountFilter;
import dev.financas.ledger.application.account.AccountOptionsUseCase;
import dev.financas.ledger.application.account.AccountTreeUseCase;
import dev.financas.ledger.application.account.CloseAccountUseCase;
import dev.financas.ledger.application.account.CreateAccountUseCase;
import dev.financas.ledger.application.account.ListAccountsUseCase;
import dev.financas.ledger.application.account.MoveAccountUseCase;
import dev.financas.ledger.application.account.UpdateAccountUseCase;
import dev.financas.ledger.domain.account.Account;
import dev.financas.ledger.domain.account.AccountClass;
import dev.financas.ledger.domain.account.AccountType;
import dev.financas.ledger.domain.account.ChartOfAccounts;

/**
 * Contas e categorias (uma conta de despesa ou de receita é uma categoria). Toda escrita devolve a
 * conta e a alteração do histórico, para a tela oferecer "Desfazer".
 */
@RestController
@RequestMapping("/api/accounts")
class AccountController {

	private final ListAccountsUseCase listAccounts;

	private final AccountOptionsUseCase options;

	private final AccountTreeUseCase tree;

	private final CreateAccountUseCase createAccount;

	private final UpdateAccountUseCase updateAccount;

	private final MoveAccountUseCase moveAccount;

	private final CloseAccountUseCase closeAccount;

	AccountController(ListAccountsUseCase listAccounts, AccountOptionsUseCase options, AccountTreeUseCase tree,
			CreateAccountUseCase createAccount,
			UpdateAccountUseCase updateAccount, MoveAccountUseCase moveAccount, CloseAccountUseCase closeAccount) {
		this.listAccounts = listAccounts;
		this.options = options;
		this.tree = tree;
		this.createAccount = createAccount;
		this.updateAccount = updateAccount;
		this.moveAccount = moveAccount;
		this.closeAccount = closeAccount;
	}

	/**
	 * Uma página das contas por posição (nunca o plano inteiro, #558): sem {@code includeArchived}, só as ativas; com
	 * {@code ids}, as pedidas e as mães delas, arquivadas inclusive (o rótulo "Lazer › Futebol").
	 */
	@GetMapping
	List<AccountView> list(@RequestParam(required = false) AccountClass klass,
			@RequestParam(required = false) AccountType type, @RequestParam(required = false) List<Long> ids,
			@RequestParam(required = false) Long parentId, @RequestParam(defaultValue = "false") boolean tracked,
			@RequestParam(defaultValue = "false") boolean children,
			@RequestParam(defaultValue = "false") boolean includeArchived,
			@RequestParam(defaultValue = "0") int offset, @RequestParam(defaultValue = "200") int limit) {
		if (ids != null) {
			return listAccounts.byIds(ids).stream().map(AccountView::of).toList();
		}
		// as acompanhadas incluem as arquivadas: uma regra antiga pode apontar para uma
		AccountFilter filter = AccountFilter.of(klass, includeArchived || tracked).withType(type);
		if (parentId != null) {
			filter = filter.withParents(List.of(parentId));
		}
		if (children) {
			filter = filter.withTopLevel(false);
		}
		if (tracked) {
			filter = filter.onlyTracked();
		}
		return listAccounts.list(filter, offset, limit).stream().map(AccountView::of).toList();
	}

	/** As categorias de topo de uma classe, cada uma com quantas filhas ativas tem. */
	@GetMapping("/options/tops")
	List<OptionView> tops(@RequestParam AccountClass klass) {
		return options.tops(klass).stream().map(o -> new OptionView(AccountView.of(o.account()), o.children())).toList();
	}

	/** As filhas ativas destas mães. */
	@GetMapping("/options/children")
	List<AccountView> children(@RequestParam List<Long> parent) {
		return options.children(parent).stream().map(AccountView::of).toList();
	}

	/** As suas contas que se escolhem (transferência, pagamento de fatura). */
	@GetMapping("/options/own")
	List<AccountView> own() {
		return options.own().stream().map(AccountView::of).toList();
	}

	/** A busca do seletor pelo caminho inteiro; {@code direction} decide o grupo principal. */
	@GetMapping("/options/search")
	SearchView search(@RequestParam String q, @RequestParam(defaultValue = "OUT") String direction) {
		AccountOptionsUseCase.Search found = options
			.search(q, "IN".equals(direction) ? AccountClass.INCOME : AccountClass.EXPENSE);
		return new SearchView(found.hits()
			.stream()
			.map(hit -> new HitView(AccountView.of(hit.account()), hit.parent() == null ? null : AccountView.of(hit.parent())))
			.toList(), found.exact());
	}

	/** Uma página da tela Categorias: a árvore das ativas e, depois, as arquivadas. */
	@GetMapping("/tree")
	TreeView tree(@RequestParam AccountClass klass, @RequestParam(defaultValue = "0") int offset,
			@RequestParam(defaultValue = "50") int limit) {
		AccountTreeUseCase.Page page = tree.page(klass, offset, limit);
		return new TreeView(page.rows()
			.stream()
			.map(row -> new TreeRowView(AccountView.of(row.account()), row.rank(), row.siblings()))
			.toList(), page.total());
	}

	/** @param children quantas filhas ativas a categoria de topo tem */
	record OptionView(AccountView account, int children) {
	}

	/** @param parent a mãe, nula nas de topo */
	record HitView(AccountView account, @Nullable AccountView parent) {
	}

	/** @param exact o texto é o nome (ou o caminho) de uma conta que já existe */
	record SearchView(List<HitView> hits, boolean exact) {
	}

	/**
	 * @param rank     o lugar entre as irmãs ativas, de zero; -1 nas arquivadas
	 * @param siblings quantas irmãs ativas; zero nas arquivadas
	 */
	record TreeRowView(AccountView account, int rank, int siblings) {
	}

	/** @param total as linhas da árvore e as arquivadas, juntas */
	record TreeView(List<TreeRowView> rows, int total) {
	}

	@PostMapping
	AccountChange create(@RequestBody CreateRequest request) {
		if (request.name() == null) {
			throw new IllegalArgumentException("Informe o nome");
		}
		return AccountChange.of(createAccount.execute(new CreateAccountUseCase.Command(request.name(), request.type(),
				request.klass(), request.parentId(), request.institution(), request.identification(),
				request.openedOn())));
	}

	/** Renomeia e/ou arquiva ou restaura; campo ausente não muda. */
	@PatchMapping("/{id}")
	AccountChange update(@PathVariable long id, @RequestBody UpdateRequest request) {
		return AccountChange.of(updateAccount.execute(id, request.name(), request.archived()));
	}

	@PostMapping("/{id}/move")
	AccountChange move(@PathVariable long id, @RequestBody MoveRequest request) {
		if (request.direction() == null) {
			throw new IllegalArgumentException("Informe a direção (UP ou DOWN)");
		}
		return AccountChange.of(moveAccount.execute(id, request.direction()));
	}

	@PostMapping("/{id}/close")
	AccountChange close(@PathVariable long id, @RequestBody CloseRequest request) {
		if (request.on() == null) {
			throw new IllegalArgumentException("Informe a data do encerramento");
		}
		return AccountChange.of(closeAccount.execute(id, request.on()));
	}

	record CreateRequest(@Nullable String name, @Nullable AccountType type, @Nullable AccountClass klass,
			@Nullable Long parentId, @Nullable String institution, @Nullable String identification,
			@Nullable LocalDate openedOn) {
	}

	record UpdateRequest(@Nullable String name, @Nullable Boolean archived) {
	}

	record MoveRequest(ChartOfAccounts.@Nullable Direction direction) {
	}

	record CloseRequest(@Nullable LocalDate on) {
	}

	/** @param changeSetId a alteração do histórico; nulo se nada mudou */
	record AccountChange(AccountView account, @Nullable Long changeSetId) {

		static AccountChange of(Recorded<Account> recorded) {
			return new AccountChange(AccountView.of(recorded.value()), recorded.changeSetId());
		}
	}
}
