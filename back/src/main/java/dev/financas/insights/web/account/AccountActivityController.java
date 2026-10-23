package dev.financas.insights.web.account;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import org.jspecify.annotations.Nullable;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import dev.financas.insights.application.account.GetAccountActivityUseCase;
import dev.financas.insights.application.account.GetAccountActivityUseCase.AccountSummary;
import dev.financas.insights.application.account.GetAccountActivityUseCase.NetWorthView;
import dev.financas.insights.domain.account.AccountActivity;
import dev.financas.insights.domain.account.Day;
import dev.financas.insights.domain.account.Highlight;
import dev.financas.insights.domain.account.MonthBook;
import dev.financas.ledger.domain.account.AccountClass;
import dev.financas.ledger.domain.account.AccountType;
import dev.financas.ledger.domain.balance.BalanceCheck;
import dev.financas.ledger.domain.balance.DateRange;

/** A tela Conta: o patrimônio, cada conta acompanhada e o detalhe de uma. Valores no sinal da classe. */
@RestController
class AccountActivityController {

	private final GetAccountActivityUseCase accounts;

	AccountActivityController(GetAccountActivityUseCase accounts) {
		this.accounts = accounts;
	}

	/** O patrimônio no fim do dia ({@code date}; sem ele, hoje). */
	@GetMapping("/api/net-worth")
	NetWorthResponse netWorth(@RequestParam(required = false) LocalDate date) {
		return NetWorthResponse.of(accounts.netWorth(date));
	}

	@GetMapping("/api/accounts/{id}/activity")
	ActivityResponse activity(@PathVariable long id) {
		return ActivityResponse.of(accounts.activity(id));
	}

	/** @param total ativos − passivos */
	record NetWorthResponse(LocalDate date, BigDecimal assets, BigDecimal liabilities, BigDecimal total,
			List<AccountResponse> accounts) {

		static NetWorthResponse of(NetWorthView view) {
			return new NetWorthResponse(view.date(), view.netWorth().assets(), view.netWorth().liabilities(),
					view.netWorth().total(), view.accounts().stream().map(AccountResponse::of).toList());
		}
	}

	record AccountResponse(long accountId, String name, AccountClass klass, AccountType type, @Nullable LocalDate closedOn,
			BigDecimal balance, BigDecimal balanceWithPending, @Nullable AnchorView lastAnchor, List<DateRange> coverage) {

		static AccountResponse of(AccountSummary summary) {
			return new AccountResponse(summary.account().id(), summary.account().name(), summary.account().klass(),
					summary.account().type(), summary.account().closedOn(), summary.balance(),
					summary.balanceWithPending(), AnchorView.of(summary.lastAnchor()), summary.coverage());
		}
	}

	record ActivityResponse(long accountId, BigDecimal balance, BigDecimal balanceWithPending, @Nullable AnchorView lastAnchor,
			List<DateRange> coverage, List<Day> days, List<MonthBook> months, List<Highlight> highlights) {

		static ActivityResponse of(AccountActivity activity) {
			return new ActivityResponse(activity.accountId(), activity.balance(), activity.balanceWithPending(),
					AnchorView.of(activity.lastAnchor()), activity.coverage(), activity.days(), activity.months(),
					activity.highlights());
		}
	}

	/**
	 * Uma âncora conferida, no sinal do livro (como em {@code GET /api/accounts/{id}/anchors}).
	 *
	 * @param difference informado − calculado
	 */
	record AnchorView(LocalDate date, BigDecimal balance, BigDecimal computed, BigDecimal difference,
			boolean matches) {

		static AnchorView of(BalanceCheck check) {
			return check == null ? null
					: new AnchorView(check.assertion().date(), check.assertion().balance(), check.computed(),
							check.difference(), check.matches());
		}
	}
}
