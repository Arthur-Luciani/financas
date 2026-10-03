package dev.financas.application.rule;

import org.springframework.stereotype.Component;

import dev.financas.domain.rule.Classifier;

/**
 * Caso de uso: o retrato do cadastro (favorecidos e regras), para as respostas resolverem
 * o nome de cada transacao e a regra que ela segue.
 */
@Component
public class GetClassifierUseCase {

	private final Reclassifier reclassifier;

	public GetClassifierUseCase(Reclassifier reclassifier) {
		this.reclassifier = reclassifier;
	}

	public Classifier execute() {
		return reclassifier.classifier();
	}
}
