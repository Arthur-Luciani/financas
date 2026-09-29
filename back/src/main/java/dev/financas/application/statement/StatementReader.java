package dev.financas.application.statement;

import dev.financas.domain.statement.ParsedStatement;

/**
 * Port de leitura do arquivo de extrato do banco (hoje: PDF do Santander), implementado
 * por {@code infra.statement}.
 */
public interface StatementReader {

	/**
	 * @throws UnreadableStatementException se o arquivo nao for um extrato reconhecido
	 */
	ParsedStatement read(byte[] file);
}
