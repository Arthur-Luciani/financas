package dev.financas.presentation.web.review;

import java.time.YearMonth;
import java.util.List;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import dev.financas.application.payee.GetPayeeBookUseCase;
import dev.financas.application.review.CategorizeInReviewUseCase;
import dev.financas.application.review.ListPendingUseCase;
import dev.financas.application.review.ReviewResult;
import dev.financas.application.review.UndoReviewUseCase;
import dev.financas.domain.payee.PayeeBook;
import dev.financas.domain.transaction.Transaction;
import dev.financas.presentation.web.transaction.TransactionResponse;

/**
 * Adapter HTTP da fila de revisao. O corpo devolvido por {@code POST /{id}} e exatamente
 * o que {@code POST /undo} recebe para desfazer a decisao.
 */
@RestController
@RequestMapping("/api/review")
public class ReviewController {

	private final ListPendingUseCase listPendingUseCase;
	private final CategorizeInReviewUseCase categorizeInReviewUseCase;
	private final UndoReviewUseCase undoReviewUseCase;
	private final GetPayeeBookUseCase getPayeeBookUseCase;

	public ReviewController(ListPendingUseCase listPendingUseCase,
			CategorizeInReviewUseCase categorizeInReviewUseCase, UndoReviewUseCase undoReviewUseCase,
			GetPayeeBookUseCase getPayeeBookUseCase) {
		this.listPendingUseCase = listPendingUseCase;
		this.categorizeInReviewUseCase = categorizeInReviewUseCase;
		this.undoReviewUseCase = undoReviewUseCase;
		this.getPayeeBookUseCase = getPayeeBookUseCase;
	}

	/** {@code GET /api/review/pending?period=2026-08}; sem {@code period}, todos os meses. */
	@GetMapping("/pending")
	public List<PendingResponse> pending(@RequestParam(required = false) YearMonth period) {
		PayeeBook book = getPayeeBookUseCase.execute();
		return listPendingUseCase.execute(period).stream().map(t -> PendingResponse.from(t, book)).toList();
	}

	@PostMapping("/{transactionId}")
	public ReviewResult categorize(@PathVariable long transactionId, @RequestBody CategorizeRequest request) {
		return categorizeInReviewUseCase.execute(new CategorizeInReviewUseCase.Command(transactionId,
				request.categoryId(), request.extraordinary(), request.scopeOrRemember(), request.title()));
	}

	@PostMapping("/undo")
	public ResponseEntity<Void> undo(@RequestBody ReviewResult decision) {
		undoReviewUseCase.execute(decision);
		return ResponseEntity.noContent().build();
	}

	/**
	 * @param scope    {@code ONLY_THIS}, {@code PAYEE} ("lembrar para Fulano") ou
	 *                 {@code AMOUNT} ("lembrar quando for R$ X"); ausente = {@code remember}
	 * @param remember forma antiga de {@code PAYEE}
	 * @param title    nome digitado; ausente = nao mexe, vazio = tira
	 */
	public record CategorizeRequest(long categoryId, boolean extraordinary, CategorizeInReviewUseCase.Scope scope,
			Boolean remember, String title) {

		CategorizeInReviewUseCase.Scope scopeOrRemember() {
			if (scope != null) {
				return scope;
			}
			return Boolean.TRUE.equals(remember) ? CategorizeInReviewUseCase.Scope.PAYEE
					: CategorizeInReviewUseCase.Scope.ONLY_THIS;
		}
	}

	/**
	 * Transacao pendente + o que a tela precisa para agrupar e sugerir.
	 *
	 * @param counterpartyKey   favorecido normalizado: pendentes com a mesma chave saem
	 *                          juntas quando o usuario pede para lembrar
	 * @param rememberByDefault padrao do "lembrar para as proximas" (falso para pessoa e
	 *                          favorecido generico)
	 */
	public record PendingResponse(TransactionResponse transaction, String counterpartyKey,
			boolean rememberByDefault) {

		static PendingResponse from(Transaction t, PayeeBook book) {
			return new PendingResponse(TransactionResponse.from(t, book), t.counterpartyKey(), t.remembersByDefault());
		}
	}
}
