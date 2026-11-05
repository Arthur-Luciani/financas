package dev.financas.classification.web.order;

import java.time.Instant;
import java.util.NoSuchElementException;

import org.jspecify.annotations.Nullable;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import dev.financas.classification.application.order.OrderResultUseCase;
import dev.financas.classification.application.order.OrderResultUseCase.Result;
import dev.financas.classification.application.order.OrderResultUseCase.Status;

/** O resultado da busca do pedido de uma transação e o "buscar de novo" (ADR-0045). */
@RestController
@RequestMapping("/api/orders/{transactionId}")
class OrderController {

	private final OrderResultUseCase orders;

	OrderController(OrderResultUseCase orders) {
		this.orders = orders;
	}

	/** 404 se a transação ainda não foi buscada. */
	@GetMapping
	OrderResultView get(@PathVariable long transactionId) {
		return orders.find(transactionId)
			.map(OrderResultView::of)
			.orElseThrow(() -> new NoSuchElementException("Esta transação ainda não foi buscada no email"));
	}

	/** Busca de novo, síncrona: 409 se já achou, 422 se não é gasto, 503 com o Gmail ou o modelo fora. */
	@PostMapping("/search")
	OrderResultView search(@PathVariable long transactionId) {
		return OrderResultView.of(orders.searchAgain(transactionId));
	}

	/** {@code name} só no "achou"; {@code searchedAt} é quando foi buscada. */
	record OrderResultView(Status status, @Nullable String name, @Nullable Instant searchedAt, boolean configured) {

		static OrderResultView of(Result result) {
			return new OrderResultView(result.status(), result.name(), result.searchedAt(), result.configured());
		}
	}
}
