package dev.financas.classification.web.payee;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import org.jspecify.annotations.Nullable;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import dev.financas.classification.application.ClassificationAggregates;
import dev.financas.classification.application.company.CompanyNames;
import dev.financas.classification.application.payee.EditPayeesUseCase;
import dev.financas.classification.application.payee.ListPayeesUseCase;
import dev.financas.classification.application.payee.StandardizePayeeNamesUseCase;
import dev.financas.classification.domain.payee.DisplayNames;
import dev.financas.classification.domain.payee.Payee;
import dev.financas.classification.domain.payee.PayeeIdentifier;
import dev.financas.classification.domain.payee.PayeeNameSource;
import dev.financas.classification.domain.payee.PayeeNames;
import dev.financas.history.application.GetHistoryUseCase;
import dev.financas.history.application.Recorded;
import dev.financas.history.web.ChangeSetView;

/** A tela Favorecidos (ADR-0008): listar, cadastrar, editar o padrão, juntar e separar. */
@RestController
@RequestMapping("/api/payees")
class PayeeController {

	private static final int MAX_SIGNATURE = 300;

	private final ListPayeesUseCase listPayees;

	private final EditPayeesUseCase editPayees;

	private final GetHistoryUseCase history;

	private final StandardizePayeeNamesUseCase standardize;

	private final CompanyNames companyNames;

	PayeeController(ListPayeesUseCase listPayees, EditPayeesUseCase editPayees, GetHistoryUseCase history,
			StandardizePayeeNamesUseCase standardize, CompanyNames companyNames) {
		this.companyNames = companyNames;
		this.listPayees = listPayees;
		this.editPayees = editPayees;
		this.history = history;
		this.standardize = standardize;
	}

	/**
	 * @param createdAt quando foi cadastrado; nulo se antes das datas (ADR-0033, item 3)
	 * @param updatedAt quando o que ele decide mudou pela última vez; nulo se nunca, depois das datas
	 */
	record PayeeView(long id, String name, PayeeNameSource nameSource, @Nullable String nickname,
			List<PayeeIdentifier> identifiers, @Nullable Instant createdAt, @Nullable Instant updatedAt) {

		static PayeeView of(Payee p, @Nullable Instant updatedAt, Map<String, String> companies) {
			PayeeNames.Shown shown = PayeeNames.of(p, null, companies)
				.orElseGet(() -> new PayeeNames.Shown(DisplayNames.of(p.label()), PayeeNameSource.REPORTED));
			return new PayeeView(p.id(), shown.name(), shown.source(), p.nickname(), List.copyOf(p.identifiers()),
					p.stamp() == null ? null : p.stamp().createdAt(), updatedAt);
		}
	}

	/**
	 * @param id       nulo = nome visto ainda sem cadastro
	 * @param ruleHint por que ele pede uma regra (ADR-0039); nulo se não pede
	 */
	record PayeeEntry(@Nullable Long id, String name, PayeeNameSource nameSource, @Nullable String nickname,
			List<ListPayeesUseCase.IdentifierCount> identifiers, int transactionCount, BigDecimal total, @Nullable LocalDate firstDate, @Nullable LocalDate lastDate,
			List<ListPayeesUseCase.MergeSuggestion> mergeSuggestions, List<Long> ruleIds, List<Long> factAccountIds,
			@Nullable Instant createdAt, @Nullable Instant updatedAt, ListPayeesUseCase.@Nullable RuleHint ruleHint,
			ListPayeesUseCase.@Nullable CompanyCard company) {
	}

	record PayeeChange(PayeeView payee, @Nullable Long changeSetId) {

		static PayeeChange of(Recorded<Payee> recorded, @Nullable Instant updatedAt, Map<String, String> companies) {
			return new PayeeChange(PayeeView.of(recorded.value(), updatedAt, companies), recorded.changeSetId());
		}
	}

	/** Cadastrar a contraparte de uma transação ({@code transactionId}) ou um nome ({@code name}). */
	record CreateRequest(@Nullable Long transactionId, @Nullable String name) {
	}

	record UpdateRequest(@Nullable String nickname) {
	}

	/** Juntar outro favorecido ({@code otherId}) ou um nome sem cadastro ({@code name}). */
	record MergeRequest(@Nullable Long otherId, @Nullable String name) {
	}

	record SeparateRequest(PayeeIdentifier.@Nullable Kind kind, @Nullable String value) {
	}

	private PayeeChange changed(Recorded<Payee> recorded) {
		return PayeeChange.of(recorded, editPayees.updatedAt(recorded.value()),
				companyNames.of(recorded.value()));
	}

	@GetMapping
	List<PayeeEntry> list() {
		return listPayees.execute()
			.stream()
			.map(e -> new PayeeEntry(e.id(), e.name(), e.nameSource(), e.nickname(), e.identifiers(), e.transactionCount(), e.total(), e.firstDate(), e.lastDate(), e.mergeSuggestions(), e.ruleIds(),
					e.factAccountIds(), e.createdAt(), e.updatedAt(), e.ruleHint(), e.company()))
			.toList();
	}

	record DismissMergeRequest(@Nullable String signature) {
	}

	/** "São diferentes": o par deixa de ser sugerido para juntar. */
	@PostMapping("/merge-suggestions/dismissed")
	void dismissMerge(@RequestBody DismissMergeRequest request) {
		if (request.signature() == null || !request.signature().startsWith("MERGE:") || request.signature().length() > MAX_SIGNATURE) {
			throw new IllegalArgumentException("Informe a sugestão a dispensar");
		}
		listPayees.dismissMerge(request.signature());
	}

	/** A prévia do "Padronizar nomes": o que seria gravado como apelido, sem gravar. */
	@GetMapping("/standardize")
	List<StandardizePayeeNamesUseCase.Proposal> standardizePreview() {
		return standardize.preview();
	}

	record Standardized(int count, @Nullable Long changeSetId) {
	}

	/** Grava os apelidos da prévia numa alteração só; sem nada a padronizar, {@code changeSetId} é nulo. */
	@PostMapping("/standardize")
	Standardized standardizeApply() {
		Recorded<Integer> recorded = standardize.apply();
		return new Standardized(recorded.value(), recorded.changeSetId());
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
		return changed(editPayees.update(id, request.nickname()));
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
	List<ChangeSetView> history(@PathVariable long id) {
		return history.of(ClassificationAggregates.PAYEE, id).stream().map(ChangeSetView::of).toList();
	}
}
