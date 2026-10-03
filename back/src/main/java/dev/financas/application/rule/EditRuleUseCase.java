package dev.financas.application.rule;

import java.util.ArrayList;
import java.util.List;
import java.util.NoSuchElementException;

import org.springframework.stereotype.Component;

import dev.financas.domain.rule.Classifier;
import dev.financas.domain.rule.Rule;

/**
 * Casos de uso de uma regra fora da sidebar (a tela Regras, ADR-0012, item 6). Por
 * enquanto, a previa: criar (no topo), editar (no lugar) ou excluir, sem gravar.
 */
@Component
public class EditRuleUseCase {

	private final Reclassifier reclassifier;
	private final RulePreviewer previewer;

	public EditRuleUseCase(Reclassifier reclassifier, RulePreviewer previewer) {
		this.reclassifier = reclassifier;
		this.previewer = previewer;
	}

	/**
	 * O que mudaria: com {@code rule.id()} nulo, uma regra nova no topo; com id, a regra
	 * editada no lugar (a prioridade dela, salvo outra dada) ou, com {@code delete}, excluida.
	 */
	public RulePreviewer.Preview preview(Rule rule, boolean delete) {
		Classifier classifier = reclassifier.classifier();
		List<Rule> rules = new ArrayList<>(classifier.rules());
		Rule draft;
		if (rule.id() == null) {
			int top = rules.stream().mapToInt(Rule::priority).min().orElse(1) - 1;
			draft = rule.withId(RulePreviewer.DRAFT_ID).withPriority(top);
		}
		else {
			Rule current = rules.stream()
				.filter(r -> r.id().equals(rule.id()))
				.findFirst()
				.orElseThrow(() -> new NoSuchElementException("Regra " + rule.id() + " não existe"));
			rules.remove(current);
			draft = rule.priority() == 0 ? rule.withPriority(current.priority()) : rule;
		}
		if (delete) {
			return previewer.preview(Classifier.of(classifier.payees(), rules), null, null, t -> t);
		}
		if (classifier.onlyIdentifiesGeneric(draft)) {
			throw new IllegalArgumentException(
					"Favorecido genérico agrega compras diferentes: acrescente uma condição (valor, descrição…)");
		}
		rules.add(draft);
		return previewer.preview(Classifier.of(classifier.payees(), rules), draft, null, t -> t);
	}
}
