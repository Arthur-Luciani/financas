package dev.financas.insights.web.recurring;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;

import org.jspecify.annotations.Nullable;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import dev.financas.insights.application.recurring.GetRecurringUseCase;
import dev.financas.insights.domain.recurring.RecurringCandidate;
import dev.financas.insights.domain.recurring.RecurringItem;
import dev.financas.insights.domain.recurring.RecurringOverview;
import dev.financas.insights.domain.recurring.RecurringPayment;

/** Os Recorrentes: o que se repete todo mês, e o "não é recorrente". */
@RestController
@RequestMapping("/api/recurring")
class RecurringController {

	private final GetRecurringUseCase recurring;

	RecurringController(GetRecurringUseCase recurring) {
		this.recurring = recurring;
	}

	/** @param period o mês de referência; sem ele, o último mês com dado */
	@GetMapping
	RecurringResponse recurring(@RequestParam(required = false) YearMonth period) {
		return RecurringResponse.of(recurring.overview(period));
	}

	@PostMapping("/dismiss")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void dismiss(@RequestBody GroupRequest request) {
		recurring.dismiss(request.groupKey());
	}

	@PostMapping("/restore")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void restore(@RequestBody GroupRequest request) {
		recurring.restore(request.groupKey());
	}

	record GroupRequest(@Nullable String groupKey) {
	}

	/**
	 * @param months     os meses considerados (até seis com dado)
	 * @param committed  a soma dos valores típicos dos recorrentes
	 * @param dailySpent o gasto do dia a dia no mês de referência
	 */
	record RecurringResponse(YearMonth period, List<YearMonth> months, List<Item> items, List<Item> dismissed,
			BigDecimal committed, BigDecimal dailySpent) {

		static RecurringResponse of(RecurringOverview overview) {
			return new RecurringResponse(overview.period(), overview.months(),
					overview.items().stream().map(Item::of).toList(),
					overview.dismissed().stream().map(payment -> Item.of(payment, null, null)).toList(),
					overview.committed(), overview.dailySpent());
		}
	}

	/**
	 * Um recorrente.
	 *
	 * @param groupKey      a identidade (o que vai no "não é recorrente")
	 * @param name          o nome da ocorrência mais recente
	 * @param categoryId    a categoria da ocorrência mais recente; nula se pendente
	 * @param confident     falso com só dois meses ("provável")
	 * @param paidAmount    quanto saiu no mês de referência; nulo se não apareceu
	 * @param occurrences   as ocorrências, por data
	 */
	record Item(String groupKey, String name, @Nullable Long categoryId, @Nullable Long latestTransactionId, BigDecimal typicalAmount,
			List<YearMonth> months, boolean confident, @Nullable BigDecimal paidAmount, @Nullable LocalDate paidOn,
			List<Occurrence> occurrences) {

		static Item of(RecurringItem item) {
			return of(item.payment(), item.paidAmount(), item.paidOn());
		}

		static Item of(RecurringPayment payment, BigDecimal paidAmount, LocalDate paidOn) {
			return new Item(payment.groupKey(), payment.latest().name(), payment.latest().categoryId(),
					payment.latest().transactionId(),
					payment.typicalAmount(), payment.months(), payment.confident(), paidAmount, paidOn,
					payment.occurrences().stream().map(Occurrence::of).toList());
		}
	}

	record Occurrence(Long transactionId, LocalDate date, BigDecimal amount, String name) {

		static Occurrence of(RecurringCandidate candidate) {
			return new Occurrence(candidate.transactionId(), candidate.date(), candidate.amount(), candidate.name());
		}
	}
}
