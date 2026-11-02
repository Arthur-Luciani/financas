package dev.financas.classification.web.order;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import org.jspecify.annotations.Nullable;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import dev.financas.classification.application.order.OrderCoverageUseCase;

/** A cobertura da busca de pedidos no email (ADR-0042): para a análise, sem tela. */
@RestController
@RequestMapping("/api/orders")
class OrderController {

	private final OrderCoverageUseCase coverage;

	OrderController(OrderCoverageUseCase coverage) {
		this.coverage = coverage;
	}

	record WithoutEmailView(long id, LocalDate date, BigDecimal value, String name) {
	}

	record NewLayoutView(String store, String signature, java.time.Instant at) {
	}

	/**
	 * @param newLayouts os layouts de email vistos pela primeira vez no período, por loja
	 * @param unreadByTranslator os emails que o tradutor da loja reconheceu e não leu no período, por loja
	 * @param byTranslator os achados por tradutor
	 * @param withoutEmail os gastos buscados em que nenhum email tinha o valor
	 */
	record CoverageView(LocalDate from, LocalDate to, int searched, int found, Map<String, Integer> byTranslator,
			int ambiguous, int nothing, List<WithoutEmailView> withoutEmail, List<NewLayoutView> newLayouts,
			Map<String, Integer> unreadByTranslator) {
	}

	/** Sem {@code from} e {@code to} (datas ISO), os últimos 30 dias. */
	@GetMapping("/coverage")
	CoverageView coverage(@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) @Nullable LocalDate from,
			@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) @Nullable LocalDate to) {
		OrderCoverageUseCase.Coverage result = coverage.coverage(from, to);
		return new CoverageView(result.from(), result.to(), result.searched(), result.found(), result.byTranslator(),
				result.ambiguous(), result.nothing(),
				result.withoutEmail()
					.stream()
					.map(w -> new WithoutEmailView(w.id(), w.date(), w.value(), w.name()))
					.toList(),
				result.newLayouts().stream().map(l -> new NewLayoutView(l.store(), l.signature(), l.at())).toList(),
				result.unreadByTranslator());
	}
}
