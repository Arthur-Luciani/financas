package dev.financas.classification.infra.resolution;

import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import dev.financas.classification.application.Reclassifier;

/**
 * Na subida, regrava a resolução das transações que ainda não têm (as de antes da V4) ou que mudou (a
 * escrita dos nomes vindos do banco, por exemplo); só grava o que mudou. Não muda decisão, então não
 * abre alteração no histórico (ADR-0012, item 9).
 */
@Component
class ResolutionsOnStartup implements ApplicationRunner {

	private final Reclassifier reclassifier;

	ResolutionsOnStartup(Reclassifier reclassifier) {
		this.reclassifier = reclassifier;
	}

	@Override
	@Transactional
	public void run(ApplicationArguments args) {
		reclassifier.refreshResolutions(null);
	}
}
