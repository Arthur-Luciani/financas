package dev.financas.classification.web.split;

import java.math.BigDecimal;
import java.util.List;
import java.util.Set;

import org.jspecify.annotations.Nullable;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import dev.financas.classification.application.split.SplitBillUseCase;
import dev.financas.history.application.Recorded;
import dev.financas.ledger.domain.transaction.Transaction;
import dev.financas.ledger.web.transaction.TransactionView;

/** O racha de uma saída (ADR-0048): a parte do usuário numa categoria e uma parte por devedor. */
@RestController
class SplitBillController {

	private final SplitBillUseCase splitBill;

	SplitBillController(SplitBillUseCase splitBill) {
		this.splitBill = splitBill;
	}

	/**
	 * @param accountId a conta do devedor, se já existe; senão vale o {@code name}
	 * @param payeeIds  os favorecidos cadastrados que pagam por ele
	 */
	record DebtorRequest(@Nullable Long accountId, @Nullable String name, @Nullable BigDecimal amount,
			@Nullable Set<Long> payeeIds) {
	}

	/**
	 * @param categoryId a categoria de despesa da parte do usuário
	 * @param mine       a parte do usuário, positiva
	 */
	record SplitBillRequest(@Nullable Long categoryId, @Nullable BigDecimal mine, @Nullable List<DebtorRequest> debtors) {
	}

	/** @param changeSetId a alteração do histórico, para o Desfazer */
	record SplitBillResponse(TransactionView transaction, @Nullable Long changeSetId) {
	}

	@PostMapping("/api/transactions/{id}/split-bill")
	SplitBillResponse splitBill(@PathVariable long id, @RequestBody SplitBillRequest request) {
		require(request.categoryId(), "Informe a categoria da sua parte");
		require(request.mine(), "Informe a sua parte");
		require(request.debtors(), "Informe quem deve");
		List<SplitBillUseCase.Debtor> debtors = request.debtors().stream().map(d -> {
			require(d, "Informe quem deve");
			require(d.amount(), "Informe o valor de cada devedor");
			if (d.payeeIds() != null && d.payeeIds().contains(null)) {
				throw new IllegalArgumentException("Favorecido inválido");
			}
			return new SplitBillUseCase.Debtor(d.accountId(), d.name(), d.amount(), d.payeeIds());
		}).toList();
		Recorded<Transaction> recorded = splitBill.execute(
				new SplitBillUseCase.Command(id, request.categoryId(), request.mine(), debtors));
		return new SplitBillResponse(TransactionView.of(recorded.value()), recorded.changeSetId());
	}

	private static void require(Object value, String message) {
		if (value == null) {
			throw new IllegalArgumentException(message);
		}
	}
}
