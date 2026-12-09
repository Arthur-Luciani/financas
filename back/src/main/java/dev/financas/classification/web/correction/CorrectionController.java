package dev.financas.classification.web.correction;

import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;

import org.jspecify.annotations.Nullable;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import dev.financas.classification.application.correction.CorrectTransactionUseCase;
import dev.financas.classification.application.resolution.GetResolutionUseCase;
import dev.financas.classification.application.review.ReviewUseCase;
import dev.financas.classification.application.rule.PreviewReport;
import dev.financas.classification.domain.classifier.Resolution;
import dev.financas.history.application.Recorded;
import dev.financas.ledger.domain.transaction.Transaction;
import dev.financas.ledger.web.transaction.TransactionView;

/**
 * A correção (sidebar), a revisão das pendentes e a resolução de uma transação. Toda escrita devolve
 * a alteração do histórico e a transação como ficou depois dela (já reclassificada).
 */
@RestController
class CorrectionController {

	private final CorrectTransactionUseCase correct;

	private final ReviewUseCase review;

	private final GetResolutionUseCase resolution;

	CorrectionController(CorrectTransactionUseCase correct, ReviewUseCase review, GetResolutionUseCase resolution) {
		this.correct = correct;
		this.review = review;
		this.resolution = resolution;
	}

	/**
	 * @param followedRuleId a regra que a correção edita ("Regra" na sidebar)
	 * @param ruleAccountId  a conta que as regras dão à transação hoje; nula se nenhuma
	 */
	record ResolutionView(long transactionId, @Nullable Long payeeId, @Nullable String payeeName, String name, String nameSource,
			@Nullable Long nameRuleId, @Nullable Long accountRuleId, @Nullable Long extraordinaryRuleId, @Nullable Long followedRuleId, @Nullable String groupKey,
			@Nullable Long ruleAccountId) {

		static ResolutionView of(GetResolutionUseCase.View v) {
			Resolution r = v.resolution();
			return new ResolutionView(v.transaction().id(), r.payeeId(), r.payeeName(), r.name(),
					r.nameSource().name(), r.nameRuleId(), r.accountRuleId(), r.extraordinaryRuleId(),
					v.followedRuleId(), v.groupKey(), v.ruleAccountId());
		}
	}

	/** @param outcome o que a correção gravou, para o aviso */
	record CorrectionResponse(TransactionView transaction, ResolutionView resolution, @Nullable Long changeSetId,
			OutcomeView outcome) {
	}

	/**
	 * Uma pendente na fila da revisão.
	 *
	 * @param name          o nome desta transação
	 * @param nameSource    de onde vem o nome ({@code MANUAL}, {@code RULE}, {@code NICKNAME} ou {@code REPORTED}): só as
	 *                      duas primeiras são nome próprio da transação (ADR-0046)
	 * @param payeeName     o favorecido do "Sempre para" (cadastrado ou como o banco o informa); nulo sem contraparte
	 * @param statusPending ainda não efetivada na fonte
	 * @param guesses       o palpite e até duas alternativas, nessa ordem; vazio sem base
	 */
	record ReviewItem(TransactionView transaction, String name, String nameSource, @Nullable String payeeName,
			boolean statusPending, List<Guess> guesses) {
	}

	/**
	 * Um palpite da revisão, com o motivo em números (a tela escreve a frase).
	 *
	 * @param basis    {@code PAYEE} (para onde foram as do favorecido) ou {@code SIMILAR} (favorecidos de nome
	 *                 parecido)
	 * @param count    {@code PAYEE}: quantas do favorecido foram para a conta; {@code SIMILAR}: quantos parecidos
	 *                 estão nela
	 * @param total    {@code PAYEE}: quantas do favorecido já foram classificadas; {@code SIMILAR}: quantos
	 *                 parecidos há
	 * @param examples {@code SIMILAR}: até dois nomes dos parecidos que estão na conta
	 */
	record Guess(long accountId, String basis, int count, int total, List<String> examples) {
	}

	/** Uma revisada da mesma alteração que fica onde está: a tela diz a data dela. */
	record Alike(long id, LocalDate date) {
	}

	/**
	 * Uma revisada do mês (ADR-0033, item 4).
	 *
	 * @param name      o nome desta transação
	 * @param nameSource de onde vem o nome, como no {@link ReviewItem}
	 * @param payeeName o favorecido do "Sempre para" (cadastrado ou como o banco o informa); nulo sem contraparte
	 * @param how       como ficou: {@code ONLY_THIS} (só esta), {@code PAYEE} (sempre para o favorecido),
	 *                  {@code RULE} (uma regra criada na revisão) ou {@code ALONG} (saiu junto com a escolhida)
	 * @param along     a escolhida com que ela saiu junto; nula se ela é a escolhida ou não existe mais
	 */
	record ReviewedItem(TransactionView transaction, String name, String nameSource, @Nullable String payeeName,
			String how, @Nullable Chosen along) {
	}

	/** A transação que a revisão escolheu, para "saiu junto com a de …". */
	record Chosen(long id, String name, LocalDate date) {
	}

	/**
	 * O mês na revisão.
	 *
	 * @param pending  a fila: as pendentes, da mais antiga para a mais nova
	 * @param reviewed as revisadas, da mais antiga para a mais nova
	 */
	record ReviewMonth(List<ReviewItem> pending, List<ReviewedItem> reviewed) {
	}

	/**
	 * @param leftTheQueue as outras pendentes que saíram da fila junto
	 * @param outcome      o que a decisão gravou, para o aviso
	 */
	record ReviewResponse(TransactionView transaction, ResolutionView resolution, List<Long> leftTheQueue,
			@Nullable Long changeSetId, OutcomeView outcome) {
	}

	/**
	 * O que mudar uma revisada faz (ADR-0033, item 5), antes de salvar.
	 *
	 * @param staying       as da mesma alteração de revisão que ficam onde estão
	 * @param payeeName     o favorecido; nulo sem contraparte
	 * @param ruleBefore    a conta que a regra do favorecido que decide a transação dá hoje; nula sem regra
	 */
	record ReviewEditPreview(List<Alike> staying, @Nullable String payeeName, @Nullable Long ruleBefore) {
	}

	/** @param outcome o que a mudança gravou (só esta), para o aviso */
	record ReviewEditResponse(TransactionView transaction, ResolutionView resolution, @Nullable Long changeSetId,
			OutcomeView outcome) {
	}

	@GetMapping("/api/transactions/{id}/resolution")
	ResolutionView resolution(@PathVariable long id) {
		return ResolutionView.of(resolution.of(id));
	}

	@PostMapping("/api/transactions/{id}/correction")
	CorrectionResponse correct(@PathVariable long id, @RequestBody CorrectionRequest request) {
		Recorded<CorrectTransactionUseCase.Corrected> recorded = correct.correct(request.toCommand(id));
		return new CorrectionResponse(TransactionView.of(recorded.value().transaction()),
				ResolutionView.of(recorded.value().resolution()), recorded.changeSetId(),
				OutcomeView.of(recorded.value().outcome()));
	}

	@PostMapping("/api/transactions/{id}/correction/preview")
	PreviewReport preview(@PathVariable long id, @RequestBody CorrectionRequest request) {
		return correct.preview(request.toCommand(id));
	}

	/** @param month {@code yyyy-MM}; obrigatório: a Revisar nunca lê o Livro inteiro (#558) */
	@GetMapping("/api/review")
	ReviewMonth queue(@RequestParam YearMonth month) {
		ReviewUseCase.Month found = review.month(month);
		List<ReviewItem> pending = found.pending()
			.stream()
			.map(item -> new ReviewItem(TransactionView.of(item.transaction()), item.resolution().name(), item.resolution().nameSource().name(),
					item.payee(), item.statusPending(),
					item.guesses()
						.stream()
						.map(guess -> new Guess(guess.accountId(), guess.basis().name(), guess.count(), guess.total(),
								guess.examples()))
						.toList()))
			.toList();
		List<ReviewedItem> reviewed = found.reviewed()
			.stream()
			.map(item -> new ReviewedItem(TransactionView.of(item.transaction()), item.resolution().name(), item.resolution().nameSource().name(),
					item.payee(), item.how().name(),
					item.chosen() == null ? null
							: new Chosen(item.chosen().id(), item.chosenName(), item.chosen().date())))
			.toList();
		return new ReviewMonth(pending, reviewed);
	}

	@PostMapping("/api/review/{id}")
	ReviewResponse decide(@PathVariable long id, @RequestBody CorrectionRequest request) {
		if (request.accountId() == null) {
			throw new IllegalArgumentException("Informe a conta da classificação");
		}
		Recorded<ReviewUseCase.Decision> recorded = review.decide(request.toCommand(id));
		return new ReviewResponse(TransactionView.of(recorded.value().transaction()),
				ResolutionView.of(recorded.value().resolution()), recorded.value().leftTheQueue(), recorded.changeSetId(),
				OutcomeView.of(recorded.value().outcome()));
	}

	@PostMapping("/api/review/{id}/edit/preview")
	ReviewEditPreview previewEdit(@PathVariable long id, @RequestBody ReviewEditRequest request) {
		ReviewUseCase.EditPreview preview = review.previewEdit(editCommand(id, request));
		return new ReviewEditPreview(alike(preview.staying()), preview.payee(), preview.ruleBefore());
	}

	@PostMapping("/api/review/{id}/edit")
	ReviewEditResponse edit(@PathVariable long id, @RequestBody ReviewEditRequest request) {
		Recorded<ReviewUseCase.Edit> recorded = review.edit(editCommand(id, request));
		return new ReviewEditResponse(TransactionView.of(recorded.value().transaction()),
				ResolutionView.of(recorded.value().resolution()), recorded.changeSetId(),
				OutcomeView.of(recorded.value().outcome()));
	}

	private static ReviewUseCase.EditCommand editCommand(long id, ReviewEditRequest request) {
		if (request.accountId() == null) {
			throw new IllegalArgumentException("Informe a categoria");
		}
		return new ReviewUseCase.EditCommand(id, request.accountId());
	}

	private static List<Alike> alike(List<Transaction> txs) {
		return txs.stream().map(tx -> new Alike(tx.id(), tx.date())).toList();
	}
}
