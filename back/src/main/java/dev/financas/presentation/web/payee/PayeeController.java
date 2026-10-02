package dev.financas.presentation.web.payee;

import java.math.BigDecimal;
import java.util.List;
import java.util.SortedSet;

import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import dev.financas.application.history.ChangeRecorder;
import dev.financas.application.payee.EditPayeeUseCase;
import dev.financas.application.payee.ListPayeesUseCase;
import dev.financas.domain.payee.Payee;
import dev.financas.domain.payee.PayeeRule;
import dev.financas.presentation.web.ChangeResponse;

/**
 * Adapter HTTP da tela Favorecidos (ADR-0008). As mudancas respondem quantas transacoes
 * o cadastro mudou e o lote do historico ({@code {"changed": 3, "batchId": 12}}).
 */
@RestController
@RequestMapping("/api/payees")
public class PayeeController {

	private final ListPayeesUseCase listPayeesUseCase;
	private final EditPayeeUseCase editPayeeUseCase;
	private final ChangeRecorder recorder;

	public PayeeController(ListPayeesUseCase listPayeesUseCase, EditPayeeUseCase editPayeeUseCase,
			ChangeRecorder recorder) {
		this.listPayeesUseCase = listPayeesUseCase;
		this.editPayeeUseCase = editPayeeUseCase;
		this.recorder = recorder;
	}

	private ChangeResponse changed(int changed) {
		return new ChangeResponse(changed, recorder.lastBatchId());
	}

	/** Cadastrados e chaves do extrato ainda sem cadastro, com o movimento e as sugestoes. */
	@GetMapping
	public List<ListPayeesUseCase.Entry> list() {
		return listPayeesUseCase.execute();
	}

	/** Cadastra uma chave do extrato ({@code {"key": "BELTRANO AUGUSTO"}}); idempotente. */
	@PostMapping
	public PayeeResponse create(@RequestBody CreateRequest request) {
		return PayeeResponse.from(editPayeeUseCase.create(request.key()));
	}

	/** Apelido, categoria padrao e "sou eu" (o corpo traz os tres). */
	@PutMapping("/{id}")
	public ChangeResponse update(@PathVariable long id, @RequestBody UpdateRequest request) {
		return changed(editPayeeUseCase.update(id,
				new EditPayeeUseCase.Changes(request.nickname(), request.defaultCategoryId(), request.self())));
	}

	/** Junta neste o dono de {@code key}: outro favorecido ou uma chave sem cadastro. */
	@PostMapping("/{id}/merge")
	public ChangeResponse merge(@PathVariable long id, @RequestBody MergeRequest request) {
		return changed(editPayeeUseCase.merge(id, request.key()));
	}

	/** Troca as regras com condicao; a ordem da lista e a prioridade. */
	@PutMapping("/{id}/rules")
	public ChangeResponse setRules(@PathVariable long id, @RequestBody List<RuleRequest> rules) {
		return changed(editPayeeUseCase.setRules(id, rules.stream().map(RuleRequest::toDomain).toList()));
	}

	/** Separa um nome do extrato. */
	@DeleteMapping("/{id}/aliases/{key}")
	public ChangeResponse split(@PathVariable long id, @PathVariable String key) {
		return changed(editPayeeUseCase.split(id, key));
	}

	public record CreateRequest(String key) {
	}

	public record UpdateRequest(String nickname, Long defaultCategoryId, boolean self) {
	}

	public record MergeRequest(String key) {
	}

	public record RuleRequest(PayeeRule.Direction direction, BigDecimal amountMin, BigDecimal amountMax,
			String description, String title, Long categoryId) {

		PayeeRule toDomain() {
			return new PayeeRule(direction, amountMin, amountMax, description, title, categoryId);
		}
	}

	public record PayeeResponse(long id, String nickname, Long defaultCategoryId, boolean self,
			SortedSet<String> aliases) {

		static PayeeResponse from(Payee payee) {
			return new PayeeResponse(payee.id(), payee.nickname(), payee.defaultCategoryId(), payee.self(),
					payee.aliases());
		}
	}
}
