package dev.financas.ledger.web.balance;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import org.jspecify.annotations.Nullable;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import dev.financas.history.application.Recorded;
import dev.financas.ledger.application.balance.AnchorsUseCase;
import dev.financas.ledger.application.balance.GetBalanceUseCase;
import dev.financas.ledger.application.balance.GetBalanceUseCase.AccountBalance;
import dev.financas.ledger.domain.balance.BalanceCheck;
import dev.financas.ledger.domain.balance.BalanceMode;
import dev.financas.ledger.domain.balance.DateRange;

/** Saldo de uma conta numa data e as âncoras dela (conferidas, com a cobertura). */
@RestController
@RequestMapping("/api/accounts/{id}")
class BalanceController {

	private final GetBalanceUseCase getBalance;

	private final AnchorsUseCase anchors;

	BalanceController(GetBalanceUseCase getBalance, AnchorsUseCase anchors) {
		this.getBalance = getBalance;
		this.anchors = anchors;
	}

	/** O saldo no fim do dia; sem {@code mode}, só os efetivados. */
	@GetMapping("/balance")
	AccountBalance balance(@PathVariable long id, @RequestParam LocalDate date,
			@RequestParam(defaultValue = "POSTED") BalanceMode mode) {
		return getBalance.balance(id, date, mode);
	}

	@GetMapping("/anchors")
	AnchorsView anchors(@PathVariable long id) {
		return AnchorsView.of(anchors.list(id), null);
	}

	/** Grava uma âncora (no sinal do livro); a do mesmo dia é substituída. */
	@PostMapping("/anchors")
	AnchorsView record(@PathVariable long id, @RequestBody AnchorRequest request) {
		if (request.date() == null || request.balance() == null) {
			throw new IllegalArgumentException("Informe a data e o saldo");
		}
		Recorded<AnchorsUseCase.Anchors> recorded = anchors.record(id, request.date(), request.balance());
		return AnchorsView.of(recorded.value(), recorded.changeSetId());
	}

	record AnchorRequest(@Nullable LocalDate date, @Nullable BigDecimal balance) {
	}

	/**
	 * @param changeSetId a alteração do histórico ao gravar; nulo na leitura ou se a abertura não mudou
	 */
	record AnchorsView(List<AnchorView> anchors, List<DateRange> coverage, @Nullable Long changeSetId) {

		static AnchorsView of(AnchorsUseCase.Anchors anchors, Long changeSetId) {
			return new AnchorsView(anchors.checks().stream().map(AnchorView::of).toList(), anchors.coverage(),
					changeSetId);
		}
	}

	/**
	 * Uma âncora conferida, no sinal do livro.
	 *
	 * @param computed   o saldo efetivado calculado na data
	 * @param difference informado − calculado
	 */
	record AnchorView(LocalDate date, BigDecimal balance, BigDecimal computed, BigDecimal difference,
			boolean matches) {

		static AnchorView of(BalanceCheck check) {
			return new AnchorView(check.assertion().date(), check.assertion().balance(), check.computed(),
					check.difference(), check.matches());
		}
	}
}
