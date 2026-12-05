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
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import dev.financas.classification.application.ClassificationAggregates;
import dev.financas.classification.application.company.CompanyNames;
import dev.financas.classification.application.payee.EditPayeesUseCase;
import dev.financas.classification.application.payee.ListPayeesUseCase;
import dev.financas.classification.application.payee.PayeeOptionsUseCase;
import dev.financas.classification.application.payee.StandardizePayeeNamesUseCase;
import dev.financas.classification.web.rule.RuleEntry;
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

	private static final int MAX_LIMIT = 200;

	private final ListPayeesUseCase listPayees;

	private final EditPayeesUseCase editPayees;

	private final GetHistoryUseCase history;

	private final StandardizePayeeNamesUseCase standardize;

	private final CompanyNames companyNames;

	private final PayeeOptionsUseCase options;

	PayeeController(ListPayeesUseCase listPayees, EditPayeesUseCase editPayees, GetHistoryUseCase history,
			StandardizePayeeNamesUseCase standardize, CompanyNames companyNames, PayeeOptionsUseCase options) {
		this.companyNames = companyNames;
		this.options = options;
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
			ListPayeesUseCase.@Nullable CompanyCard company, List<RuleEntry> rules) {
	}

	/** Uma página de Favorecidos (#558, etapa 7); {@code general} são as primeiras regras sem favorecido. */
	record PayeePage(List<PayeeEntry> items, int total, int offset, int mergeCount, GeneralRules general) {
	}

	record GeneralRules(List<RuleEntry> items, int total) {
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

	/**
	 * A página pedida. {@code filter}: {@code ALL}, {@code WITH_RULE}, {@code NO_RULE} ou {@code MERGE}; {@code q}
	 * busca o nome, os identificadores e a conta das regras; {@code focus} pede a página que tem esse favorecido.
	 */
	@GetMapping
	PayeePage list(@RequestParam(defaultValue = "") String q,
			@RequestParam(defaultValue = "ALL") ListPayeesUseCase.Filter filter,
			@RequestParam(defaultValue = "50") int limit, @RequestParam(defaultValue = "0") int offset,
			@RequestParam(required = false) @Nullable Long focus) {
		if (limit < 1 || limit > MAX_LIMIT || offset < 0) {
			throw new IllegalArgumentException("Informe um limite de 1 a " + MAX_LIMIT + " e um deslocamento de 0 em diante");
		}
		ListPayeesUseCase.Page page = listPayees.execute(q, filter, limit, offset, focus);
		return new PayeePage(page.items()
			.stream()
			.map(i -> new PayeeEntry(i.entry().id(), i.entry().name(), i.entry().nameSource(), i.entry().nickname(),
					i.entry().identifiers(), i.entry().transactionCount(), i.entry().total(), i.entry().firstDate(),
					i.entry().lastDate(), i.entry().mergeSuggestions(), i.entry().ruleIds(), i.entry().factAccountIds(),
					i.entry().createdAt(), i.entry().updatedAt(), i.entry().ruleHint(), i.entry().company(),
					i.rules().stream().map(RuleEntry::of).toList()))
			.toList(), page.total(), page.offset(), page.mergeCount(),
				new GeneralRules(page.general().items().stream().map(RuleEntry::of).toList(), page.general().total()));
	}

	/** Uma opção do seletor de favorecido: o nome mostrado, o outro nome (com apelido) e quantas transações tem. */
	record PayeeOption(long id, String name, @Nullable String alias, int count) {
	}

	/** As opções e quantos favorecidos o cadastro tem. */
	record PayeeOptions(List<PayeeOption> items, int total) {
	}

	/**
	 * O seletor de favorecido (#573): com {@code ids}, esses favorecidos (o rótulo do escolhido); com {@code q}, os que
	 * casam por parte do nome; sem nenhum dos dois, os mais usados. Até {@code limit}.
	 */
	@GetMapping("/options")
	PayeeOptions options(@RequestParam(defaultValue = "") String q, @RequestParam(required = false) @Nullable List<Long> ids,
			@RequestParam(defaultValue = "10") int limit) {
		if (limit < 1 || limit > PayeeOptionsUseCase.MAX_LIMIT) {
			throw new IllegalArgumentException("Informe um limite de 1 a " + PayeeOptionsUseCase.MAX_LIMIT);
		}
		if (ids != null && ids.size() > PayeeOptionsUseCase.MAX_IDS) {
			throw new IllegalArgumentException("Peça até " + PayeeOptionsUseCase.MAX_IDS + " favorecidos por vez");
		}
		PayeeOptionsUseCase.Options found = ids != null && !ids.isEmpty() ? options.byIds(ids)
				: q.isBlank() ? options.mostUsed(limit) : options.search(q, limit);
		return new PayeeOptions(found.items()
			.stream()
			.map(o -> new PayeeOption(o.id(), o.name(), o.alias(), o.count()))
			.toList(), found.total());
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
