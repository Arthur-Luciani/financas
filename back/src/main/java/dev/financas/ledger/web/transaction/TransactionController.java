package dev.financas.ledger.web.transaction;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import org.jspecify.annotations.Nullable;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import dev.financas.history.application.GetHistoryUseCase;
import dev.financas.history.application.Recorded;
import dev.financas.history.web.ChangeSetView;
import dev.financas.ledger.application.LedgerAggregates;
import dev.financas.ledger.application.transaction.ClassifyTransactionUseCase;
import dev.financas.ledger.application.transaction.EditTransactionUseCase;
import dev.financas.ledger.application.transaction.GetTransactionsUseCase;
import dev.financas.ledger.application.transaction.JoinTransactionsUseCase;
import dev.financas.ledger.application.transaction.RecordTransactionUseCase;
import dev.financas.ledger.domain.transaction.Channel;
import dev.financas.ledger.domain.transaction.CounterpartyAccount;
import dev.financas.ledger.domain.transaction.EntryStatus;
import dev.financas.ledger.domain.transaction.PersonType;
import dev.financas.ledger.domain.transaction.ReportedCounterparty;
import dev.financas.ledger.domain.transaction.Transaction;

/**
 * Transações: lançar à mão, ler, classificar, dividir, juntar, separar e as demais decisões. Toda
 * escrita devolve a alteração do histórico, para a tela oferecer "Desfazer".
 */
@RestController
@RequestMapping("/api/transactions")
class TransactionController {

	private final GetTransactionsUseCase getTransactions;

	private final RecordTransactionUseCase recordTransaction;

	private final ClassifyTransactionUseCase classifyTransaction;

	private final JoinTransactionsUseCase joinTransactions;

	private final EditTransactionUseCase editTransaction;

	private final GetHistoryUseCase getHistory;

	TransactionController(GetTransactionsUseCase getTransactions, RecordTransactionUseCase recordTransaction,
			ClassifyTransactionUseCase classifyTransaction, JoinTransactionsUseCase joinTransactions,
			EditTransactionUseCase editTransaction, GetHistoryUseCase getHistory) {
		this.getTransactions = getTransactions;
		this.recordTransaction = recordTransaction;
		this.classifyTransaction = classifyTransaction;
		this.joinTransactions = joinTransactions;
		this.editTransaction = editTransaction;
		this.getHistory = getHistory;
	}

	/** As transações com data da operação no período (inclusive); com {@code accountId}, só as da conta. */
	@GetMapping
	List<TransactionView> list(@RequestParam LocalDate from, @RequestParam LocalDate to,
			@RequestParam(required = false) Long accountId) {
		return getTransactions.list(from, to, accountId).stream().map(TransactionView::of).toList();
	}

	@GetMapping("/{id}")
	TransactionView get(@PathVariable long id) {
		return TransactionView.of(getTransactions.get(id));
	}

	/** A linha do tempo da transação no histórico, do mais novo para o mais velho. */
	@GetMapping("/{id}/history")
	List<ChangeSetView> history(@PathVariable long id) {
		return getHistory.of(LedgerAggregates.TRANSACTION, id).stream().map(ChangeSetView::of).toList();
	}

	/** Lançar à mão: o fato numa conta sua; com {@code counterAccountId}, já classificado. */
	@PostMapping
	TransactionChange record(@RequestBody RecordRequest request) {
		require(request.accountId(), "Informe a conta");
		require(request.amount(), "Informe o valor");
		require(request.postedOn(), "Informe a data do lançamento");
		return TransactionChange.of(recordTransaction.execute(new RecordTransactionUseCase.Command(request.accountId(),
				request.amount(), request.postedOn(), request.date(), request.status(), request.channel(),
				request.description(), request.counterparty() == null ? null : request.counterparty().toDomain(),
				request.counterAccountId())));
	}

	@PostMapping("/{id}/classify")
	TransactionChange classify(@PathVariable long id, @RequestBody ClassifyRequest request) {
		require(request.accountId(), "Informe a conta da classificação");
		return TransactionChange.of(classifyTransaction.classify(id, request.accountId()));
	}

	@PostMapping("/{id}/split")
	TransactionChange split(@PathVariable long id, @RequestBody SplitRequest request) {
		require(request.parts(), "Informe as partes da divisão");
		for (ClassifyTransactionUseCase.Part part : request.parts()) {
			require(part.amount(), "Informe o valor de cada parte");
		}
		return TransactionChange.of(classifyTransaction.split(id, request.parts()));
	}

	@PostMapping("/{id}/join")
	TransactionChange join(@PathVariable long id, @RequestBody JoinRequest request) {
		require(request.otherId(), "Informe a transação a juntar");
		return TransactionChange.of(joinTransactions.join(id, request.otherId()));
	}

	@PostMapping("/{id}/separate")
	SeparateResponse separate(@PathVariable long id) {
		Recorded<List<Transaction>> parts = joinTransactions.separate(id);
		return new SeparateResponse(parts.value().stream().map(TransactionView::of).toList(), parts.changeSetId());
	}

	/** Nome, anotação e extraordinário: campo ausente não muda; texto vazio limpa. */
	@PatchMapping("/{id}")
	TransactionChange edit(@PathVariable long id, @RequestBody EditRequest request) {
		return TransactionChange.of(editTransaction.execute(id, request.title(), request.note(),
				request.extraordinary()));
	}

	private static void require(Object value, String message) {
		if (value == null) {
			throw new IllegalArgumentException(message);
		}
	}

	/**
	 * @param amount no sinal do livro: na conta corrente, negativo é saída
	 * @param date   a data da operação; ausente = a do lançamento
	 */
	record RecordRequest(@Nullable Long accountId, @Nullable BigDecimal amount, @Nullable LocalDate postedOn,
			@Nullable LocalDate date, @Nullable EntryStatus status, @Nullable Channel channel,
			@Nullable String description, @Nullable CounterpartyRequest counterparty, @Nullable Long counterAccountId) {
	}

	/** Quem está do outro lado; qualquer campo pode faltar. */
	record CounterpartyRequest(@Nullable String name, @Nullable String document, @Nullable PersonType personType,
			@Nullable String bank, @Nullable String branch, @Nullable String number) {

		ReportedCounterparty toDomain() {
			CounterpartyAccount account = bank == null && branch == null && number == null ? null
					: new CounterpartyAccount(bank, branch, number);
			return new ReportedCounterparty(name, document, personType, account);
		}
	}

	record ClassifyRequest(@Nullable Long accountId) {
	}

	record SplitRequest(@Nullable List<ClassifyTransactionUseCase.Part> parts) {
	}

	record JoinRequest(@Nullable Long otherId) {
	}

	record EditRequest(@Nullable String title, @Nullable String note, @Nullable Boolean extraordinary) {
	}

	/** @param changeSetId a alteração do histórico; nulo se nada mudou */
	record TransactionChange(TransactionView transaction, @Nullable Long changeSetId) {

		static TransactionChange of(Recorded<Transaction> recorded) {
			return new TransactionChange(TransactionView.of(recorded.value()), recorded.changeSetId());
		}
	}

	record SeparateResponse(List<TransactionView> transactions, @Nullable Long changeSetId) {
	}
}
