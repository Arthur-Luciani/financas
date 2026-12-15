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
 * A tela Transações: o período pela data da operação, com busca e filtros. Com {@code payeeId} ou {@code categoryId}
 * o período é opcional: sem ele, vêm as transações do favorecido de qualquer data, uma página por vez
 * ({@code offset} e {@code limit}). Com {@code provisional=true}, só as ainda não efetivadas no banco (as que o Mês
 * conta em {@code provisionalCount}); falso ou ausente não filtra.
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
			@RequestParam(required = false) Boolean pending, @RequestParam(required = false) Long payeeId,
			@RequestParam(required = false) Boolean provisional, @RequestParam(defaultValue = "0") int offset,
			@RequestParam(defaultValue = "" + SearchTransactionsUseCase.PAGE_SIZE) int limit) {
		Found found = search.search(from, to, new TransactionFilter(q, categoryId, nature, extraordinary, pending, payeeId,
				Boolean.TRUE.equals(provisional)),
				new SearchTransactionsUseCase.Page(offset, limit));
		return new SearchResponse(found.search().spent(), found.total(), found.search()
			.transactions()
			.stream()
			.map(tx -> Row.of(TransactionView.of(tx), found.labels().get(tx.id())))
			.toList());
	}

	/**
	 * @param spent o gasto das transações encontradas (positivo), pela regra do Mês: sem período, de todas, não só as da
	 *              página
	 * @param total quantas foram encontradas; sem período, as da página vêm em {@code transactions} (a partir de
	 *              {@code offset}, até {@code limit}), e com período vêm todas
	 */
	record SearchResponse(BigDecimal spent, int total, List<Row> transactions) {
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
