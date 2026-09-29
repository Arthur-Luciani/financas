package dev.financas.infra.statement;

import dev.financas.domain.statement.ParsedStatement;

/**
 * Um formato de extrato que o app sabe ler (hoje: o PDF mensal do Santander). O
 * {@link ContentStatementReader} pergunta a cada formato se ele reconhece o texto do
 * arquivo - a identificacao e pelo conteudo, nunca pelo nome ou extensao do arquivo, nem
 * pelos metadados do PDF (opcionais e sem garantia de origem).
 *
 * Para suportar outro banco (ou o OFX), basta um novo bean que implemente esta interface.
 */
interface StatementFormat {

	/** Nome para mensagens ao usuario ("extrato mensal do Santander (PDF)"). */
	String description();

	/** {@code true} se o texto tem as marcas deste formato. */
	boolean recognizes(String text);

	/**
	 * Le o extrato. A conta devolvida em {@link ParsedStatement#account()} inclui o banco
	 * ({@code "santander:0938/01.027295-4"}), para contas de bancos diferentes nunca
	 * colidirem.
	 */
	ParsedStatement parse(String text);
}
