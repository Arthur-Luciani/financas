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

import dev.financas.application.rule.GetClassifierUseCase;
import dev.financas.application.recurring.GetRecurringUseCase;
import dev.financas.application.recurring.IgnoredRecurringRepository;
import dev.financas.application.recurring.RecurringOverview;
import dev.financas.domain.rule.Classifier;
import dev.financas.domain.recurring.RecurringPayment;
import dev.financas.presentation.web.transaction.TransactionResponse;

/** Adapter HTTP dos recorrentes. */
@RestController
@RequestMapping("/api/recurring")
public class RecurringController {

	private final GetRecurringUseCase getRecurringUseCase;
	private final IgnoredRecurringRepository ignoredRepository;
	private final GetClassifierUseCase getClassifierUseCase;

	public RecurringController(GetRecurringUseCase getRecurringUseCase, IgnoredRecurringRepository ignoredRepository,
			GetClassifierUseCase getClassifierUseCase) {
		this.getRecurringUseCase = getRecurringUseCase;
		this.ignoredRepository = ignoredRepository;
		this.getClassifierUseCase = getClassifierUseCase;
	}

	/** {@code GET /api/recurring?period=2026-08}; sem {@code period}, o ultimo mes importado. */
	@GetMapping
	public RecurringResponse list(@RequestParam(required = false) YearMonth period) {
		return RecurringResponse.from(getRecurringUseCase.execute(period), getClassifierUseCase.execute());
	}

	/** "Nao e recorrente": {@code {"groupKey": "payee:3:FUTEBOL"}}. */
	@PostMapping("/ignore")
	public ResponseEntity<Void> ignore(@RequestBody KeyRequest request) {
		ignoredRepository.add(request.groupKey());
		return ResponseEntity.noContent().build();
	}

	/** Desfaz o "nao e recorrente". */
	@PostMapping("/restore")
	public ResponseEntity<Void> restore(@RequestBody KeyRequest request) {
		ignoredRepository.remove(request.groupKey());
		return ResponseEntity.noContent().build();
	}

	public record KeyRequest(String groupKey) {
	}

	/**
	 * @param committed  soma dos valores tipicos (quanto de todo mes ja esta comprometido)
	 * @param dailySpent gasto do dia a dia no mes de referencia
	 */
	public record RecurringResponse(YearMonth period, List<YearMonth> months, List<Item> items, List<Item> ignored,
			BigDecimal committed, BigDecimal dailySpent) {

		static RecurringResponse from(RecurringOverview o, Classifier book) {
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
	public record Item(String groupKey, String name, TransactionResponse latest, BigDecimal typicalAmount,
			List<YearMonth> months, BigDecimal paidAmount, LocalDate paidOn, boolean confident) {

		static Item from(RecurringPayment p, BigDecimal paidAmount, LocalDate paidOn, Classifier book) {
			// o nome do grupo: o da regra que agrupou, o apelido ou o do extrato (sem o nome
			// que o usuario deu so a ultima ocorrencia)
			return new Item(p.groupKey(), book.nameOf(p.latest().withTitle(null)).name(),
					TransactionResponse.from(p.latest(), book), p.typicalAmount(), p.months(),
					paidAmount, paidOn, p.confident());
		}
	}
}
