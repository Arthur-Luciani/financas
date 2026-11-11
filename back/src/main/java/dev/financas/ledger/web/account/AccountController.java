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

	private final CreateAccountUseCase createAccount;

	private final UpdateAccountUseCase updateAccount;

	private final MoveAccountUseCase moveAccount;

	private final CloseAccountUseCase closeAccount;

	AccountController(ListAccountsUseCase listAccounts, CreateAccountUseCase createAccount,
			UpdateAccountUseCase updateAccount, MoveAccountUseCase moveAccount, CloseAccountUseCase closeAccount) {
		this.listAccounts = listAccounts;
		this.createAccount = createAccount;
		this.updateAccount = updateAccount;
		this.moveAccount = moveAccount;
		this.closeAccount = closeAccount;
	}

	/** As contas por posição; sem {@code includeArchived}, só as ativas (as opções). */
	@GetMapping
	List<AccountView> list(@RequestParam(required = false) AccountClass klass,
			@RequestParam(defaultValue = "false") boolean includeArchived) {
		return listAccounts.list(klass, includeArchived).stream().map(AccountView::of).toList();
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
