package dev.financas.presentation.web.transaction;

import java.time.YearMonth;
import java.util.List;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import dev.financas.application.transaction.ListTransactionsUseCase;

/** Adapter HTTP de consulta de transacoes. */
@RestController
@RequestMapping("/api/transactions")
public class TransactionController {

	private final ListTransactionsUseCase listTransactionsUseCase;

	public TransactionController(ListTransactionsUseCase listTransactionsUseCase) {
		this.listTransactionsUseCase = listTransactionsUseCase;
	}

	/** {@code GET /api/transactions?period=2026-08} */
	@GetMapping
	public List<TransactionResponse> list(@RequestParam YearMonth period) {
		return listTransactionsUseCase.execute(period).stream().map(TransactionResponse::from).toList();
	}
}
