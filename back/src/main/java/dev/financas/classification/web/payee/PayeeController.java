package dev.financas.classification.web.payee;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

import org.jspecify.annotations.Nullable;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import dev.financas.classification.application.ClassificationAggregates;
import dev.financas.classification.application.payee.EditPayeesUseCase;
import dev.financas.classification.application.payee.ListPayeesUseCase;
import dev.financas.classification.application.payee.StandardizePayeeNamesUseCase;
import dev.financas.classification.domain.payee.Payee;
import dev.financas.classification.domain.payee.PayeeIdentifier;
import dev.financas.history.application.GetHistoryUseCase;
import dev.financas.history.application.Recorded;
import dev.financas.history.web.BatchView;

/** A tela Favorecidos (ADR-0008): listar, cadastrar, editar o padrão, juntar e separar. */
@RestController
@RequestMapping("/api/payees")
class PayeeController {

	private final ListPayeesUseCase listPayees;

	private final EditPayeesUseCase editPayees;

	private final GetHistoryUseCase history;

	private final StandardizePayeeNamesUseCase standardize;

	PayeeController(ListPayeesUseCase listPayees, EditPayeesUseCase editPayees, GetHistoryUseCase history,
			StandardizePayeeNamesUseCase standardize) {
		this.listPayees = listPayees;
		this.editPayees = editPayees;
		this.history = history;
		this.standardize = standardize;
	}

	/**
	 * @param defaultAccountId a conta mostrada: a da regra dele sem direção ou, sem ela, a das duas de direção
	 *                         quando é a mesma (ADR-0036); nula se não tem
	 * @param createdAt quando foi cadastrado; nulo se antes das datas (ADR-0033, item 3)
	 * @param updatedAt quando o que ele decide mudou pela última vez; nulo se nunca, depois das datas
	 */
	record PayeeView(long id, String name, @Nullable String nickname, @Nullable Long defaultAccountId,
			List<PayeeIdentifier> identifiers, @Nullable Instant createdAt, @Nullable Instant updatedAt) {

		static PayeeView of(Payee p, @Nullable Long defaultAccountId, @Nullable Instant updatedAt) {
			return new PayeeView(p.id(), p.label(), p.nickname(), defaultAccountId, List.copyOf(p.identifiers()),
					p.stamp() == null ? null : p.stamp().createdAt(), updatedAt);
		}
	}

	/** @param id nulo = nome visto ainda sem cadastro */
	record PayeeEntry(@Nullable Long id, String name, @Nullable String nickname, @Nullable Long defaultAccountId,
			List<PayeeIdentifier> identifiers, int transactionCount, BigDecimal total, @Nullable LocalDate lastDate,
			List<ListPayeesUseCase.MergeSuggestion> mergeSuggestions, List<Long> ruleIds, List<Long> factAccountIds,
			@Nullable Instant createdAt, @Nullable Instant updatedAt) {
	}

	record PayeeChange(PayeeView payee, @Nullable Long batchId) {

		static PayeeChange of(Recorded<Payee> recorded, @Nullable Long defaultAccountId, @Nullable Instant updatedAt) {
			return new PayeeChange(PayeeView.of(recorded.value(), defaultAccountId, updatedAt), recorded.batchId());
		}
	}

	/** Cadastrar a contraparte de uma transação ({@code transactionId}) ou um nome ({@code name}). */
	record CreateRequest(@Nullable Long transactionId, @Nullable String name) {
	}

	record UpdateRequest(@Nullable String nickname, @Nullable Long defaultAccountId) {
	}

	/** Juntar outro favorecido ({@code otherId}) ou um nome sem cadastro ({@code name}). */
	record MergeRequest(@Nullable Long otherId, @Nullable String name) {
	}

	record SeparateRequest(PayeeIdentifier.@Nullable Kind kind, @Nullable String value) {
	}

	private PayeeChange changed(Recorded<Payee> recorded) {
		return PayeeChange.of(recorded, editPayees.shownAccount(recorded.value()),
				editPayees.updatedAt(recorded.value()));
	}

	@GetMapping
	List<PayeeEntry> list() {
		return listPayees.execute()
			.stream()
			.map(e -> new PayeeEntry(e.id(), e.name(), e.nickname(), e.defaultAccountId(),
					e.identifiers(), e.transactionCount(), e.total(), e.lastDate(), e.mergeSuggestions(), e.ruleIds(),
					e.factAccountIds(), e.createdAt(), e.updatedAt()))
			.toList();
	}

	/** A prévia do "Padronizar nomes": o que seria gravado como apelido, sem gravar. */
	@GetMapping("/standardize")
	List<StandardizePayeeNamesUseCase.Proposal> standardizePreview() {
		return standardize.preview();
	}

	record Standardized(int count, @Nullable Long batchId) {
	}

	/** Grava os apelidos da prévia num lote só; sem nada a padronizar, {@code batchId} é nulo. */
	@PostMapping("/standardize")
	Standardized standardizeApply() {
		Recorded<Integer> recorded = standardize.apply();
		return new Standardized(recorded.value(), recorded.batchId());
	}

	@PostMapping
	PayeeChange create(@RequestBody CreateRequest request) {
		if (request.transactionId() != null) {
			return changed(editPayees.createFor(request.transactionId()));
		}
		if (request.name() == null) {
			throw new IllegalArgumentException("Informe a transação ou o nome");
		}
		return changed(editPayees.createForName(request.name()));
	}

	@PutMapping("/{id}")
	PayeeChange update(@PathVariable long id, @RequestBody UpdateRequest request) {
		return changed(editPayees.update(id, new EditPayeesUseCase.Changes(request.nickname(), request.defaultAccountId())));
	}

	@PostMapping("/{id}/merge")
	PayeeChange merge(@PathVariable long id, @RequestBody MergeRequest request) {
		if (request.otherId() != null) {
			return changed(editPayees.merge(id, request.otherId()));
		}
		if (request.name() == null) {
			throw new IllegalArgumentException("Informe o favorecido ou o nome a juntar");
		}
		return changed(editPayees.addName(id, request.name()));
	}

	@PostMapping("/{id}/separate")
	PayeeChange separate(@PathVariable long id, @RequestBody SeparateRequest request) {
		if (request.kind() == null || request.value() == null) {
			throw new IllegalArgumentException("Informe o identificador a separar");
		}
		return changed(editPayees.separate(id, new PayeeIdentifier(request.kind(), request.value())));
	}

	@GetMapping("/{id}/history")
	List<BatchView> history(@PathVariable long id) {
		return history.of(ClassificationAggregates.PAYEE, id).stream().map(BatchView::of).toList();
	}
}
