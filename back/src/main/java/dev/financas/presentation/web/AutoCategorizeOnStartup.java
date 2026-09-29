package dev.financas.presentation.web;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

import dev.financas.application.transaction.AutoCategorizer;

/**
 * Na subida do app, aplica a categorizacao automatica as transacoes pendentes. Cobre os
 * extratos importados antes de existir categorizacao (e e inofensivo depois: so mexe em
 * pendentes e e idempotente).
 */
@Component
class AutoCategorizeOnStartup {

	private static final Logger log = LoggerFactory.getLogger(AutoCategorizeOnStartup.class);

	private final AutoCategorizer autoCategorizer;

	AutoCategorizeOnStartup(AutoCategorizer autoCategorizer) {
		this.autoCategorizer = autoCategorizer;
	}

	@EventListener(ApplicationReadyEvent.class)
	void categorizePending() {
		int count = autoCategorizer.categorizePending();
		if (count > 0) {
			log.info("Categorizacao automatica na subida: {} transacoes", count);
		}
	}
}
