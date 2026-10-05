package dev.financas.application.history;

/**
 * O que e gravado a partir das decisoes e do cadastro, sem ser decisao (o nome resolvido de
 * cada transacao, ADR-0012 item 9). O {@link ChangeRecorder} manda refazer ao fim de cada
 * lote, antes de grava-lo: todo caminho que muda decisao, fato ou cadastro passa por um
 * lote, entao o gravado nunca fica para tras.
 */
public interface DerivedState {

	/** Grava de novo o que mudou; nao mexe em decisoes. */
	void refresh();
}
