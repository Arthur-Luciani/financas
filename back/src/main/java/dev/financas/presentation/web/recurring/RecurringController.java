package dev.financas.presentation.web.recurring;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import dev.financas.application.payee.GetPayeeBookUseCase;
import dev.financas.application.recurring.GetRecurringUseCase;
import dev.financas.application.recurring.IgnoredRecurringRepository;
import dev.financas.application.recurring.RecurringOverview;
import dev.financas.domain.payee.PayeeBook;
import dev.financas.domain.recurring.RecurringPayment;
import dev.financas.presentation.web.transaction.TransactionResponse;

/** Adapter HTTP dos recorrentes. */
@RestController
@RequestMapping("/api/recurring")
public class RecurringController {

	private final GetRecurringUseCase getRecurringUseCase;
	private final IgnoredRecurringRepository ignoredRepository;
	private final GetPayeeBookUseCase getPayeeBookUseCase;

	public RecurringController(GetRecurringUseCase getRecurringUseCase, IgnoredRecurringRepository ignoredRepository,
			GetPayeeBookUseCase getPayeeBookUseCase) {
		this.getRecurringUseCase = getRecurringUseCase;
		this.ignoredRepository = ignoredRepository;
		this.getPayeeBookUseCase = getPayeeBookUseCase;
	}

	/** {@code GET /api/recurring?period=2026-08}; sem {@code period}, o ultimo mes importado. */
	@GetMapping
	public RecurringResponse list(@RequestParam(required = false) YearMonth period) {
		return RecurringResponse.from(getRecurringUseCase.execute(period), getPayeeBookUseCase.execute());
	}

	/** "Nao e recorrente": {@code {"counterpartyKey": "..."}}. */
	@PostMapping("/ignore")
	public ResponseEntity<Void> ignore(@RequestBody KeyRequest request) {
		ignoredRepository.add(request.counterpartyKey());
		return ResponseEntity.noContent().build();
	}

	/** Desfaz o "nao e recorrente". */
	@PostMapping("/restore")
	public ResponseEntity<Void> restore(@RequestBody KeyRequest request) {
		ignoredRepository.remove(request.counterpartyKey());
		return ResponseEntity.noContent().build();
	}

	public record KeyRequest(String counterpartyKey) {
	}

	/**
	 * @param committed  soma dos valores tipicos (quanto de todo mes ja esta comprometido)
	 * @param dailySpent gasto do dia a dia no mes de referencia
	 */
	public record RecurringResponse(YearMonth period, List<YearMonth> months, List<Item> items, List<Item> ignored,
			BigDecimal committed, BigDecimal dailySpent) {

		static RecurringResponse from(RecurringOverview o, PayeeBook book) {
			return new RecurringResponse(o.period(), o.months(),
					o.items().stream().map(i -> Item.from(i.payment(), i.paidAmount(), i.paidOn(), book)).toList(),
					o.ignored().stream().map(p -> Item.from(p, null, null, book)).toList(), o.committed(),
					o.dailySpent());
		}
	}

	/**
	 * @param latest     ocorrencia mais recente (nome, categoria atual, anotacao)
	 * @param months     meses em que apareceu
	 * @param paidAmount quanto saiu no mes de referencia; nulo se nao apareceu nele
	 * @param confident  false com so 2 meses de historico ("provavel")
	 */
	public record Item(String counterpartyKey, TransactionResponse latest, BigDecimal typicalAmount,
			List<YearMonth> months, BigDecimal paidAmount, LocalDate paidOn, boolean confident) {

		static Item from(RecurringPayment p, BigDecimal paidAmount, LocalDate paidOn, PayeeBook book) {
			return new Item(p.counterpartyKey(), TransactionResponse.from(p.latest(), book), p.typicalAmount(), p.months(),
					paidAmount, paidOn, p.confident());
		}
	}
}
