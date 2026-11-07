package dev.financas.insights.web.search;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import org.jspecify.annotations.Nullable;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import dev.financas.insights.application.search.SearchTransactionsUseCase;
import dev.financas.insights.application.search.SearchTransactionsUseCase.Found;
import dev.financas.insights.domain.search.SearchLabels;
import dev.financas.insights.domain.search.TransactionFilter;
import dev.financas.ledger.domain.transaction.Nature;
import dev.financas.ledger.web.transaction.TransactionView;

/**
 * A tela Transações: o período pela data da operação, com busca e filtros. Com {@code payeeId} o período é
 * opcional: sem ele, vêm todas as transações do favorecido.
 */
@RestController
class SearchController {

	private final SearchTransactionsUseCase search;

	SearchController(SearchTransactionsUseCase search) {
		this.search = search;
	}

	@GetMapping("/api/transactions/search")
	SearchResponse search(@RequestParam(required = false) LocalDate from,
			@RequestParam(required = false) LocalDate to,
			@RequestParam(required = false) String q, @RequestParam(required = false) Long categoryId,
			@RequestParam(required = false) Nature nature, @RequestParam(required = false) Boolean extraordinary,
			@RequestParam(required = false) Boolean pending, @RequestParam(required = false) Long payeeId) {
		Found found = search.search(from, to, new TransactionFilter(q, categoryId, nature, extraordinary, pending, payeeId));
		return new SearchResponse(found.search().spent(), found.search()
			.transactions()
			.stream()
			.map(tx -> Row.of(TransactionView.of(tx), found.labels().get(tx.id())))
			.toList());
	}

	/**
	 * @param spent o gasto das transações encontradas (positivo), pela regra do Mês
	 */
	record SearchResponse(BigDecimal spent, List<Row> transactions) {
	}

	/**
	 * Uma transação com o que a classificação resolveu.
	 *
	 * @param name      o nome mostrado
	 * @param nameSource de onde vem o nome ({@code MANUAL}, {@code RULE}, {@code NICKNAME} ou {@code REPORTED})
	 * @param payeeName o favorecido; nulo se não há
	 */
	record Row(TransactionView transaction, @Nullable String name, @Nullable String nameSource, @Nullable String payeeName) {

		static Row of(TransactionView transaction, SearchLabels labels) {
			return new Row(transaction, labels == null ? null : labels.name(), labels == null ? null : labels.nameSource(), labels == null ? null : labels.payeeName());
		}
	}
}
