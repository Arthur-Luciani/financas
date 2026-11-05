package dev.financas.boot.application.background;

import java.util.List;

import org.springframework.stereotype.Component;

import dev.financas.boot.application.background.BackgroundPublications.Failure;

/** A seção "Em segundo plano" da tela Sistema: o que falhou no trabalho por evento e o "tentar de novo" (ADR-0045). */
@Component
public class BackgroundUseCase {

	private final BackgroundPublications publications;

	public BackgroundUseCase(BackgroundPublications publications) {
		this.publications = publications;
	}

	public List<Failure> failures() {
		return publications.failures();
	}

	/** Reenvia as paradas; devolve quantas foram. */
	public int retry() {
		return publications.retryParked();
	}
}
