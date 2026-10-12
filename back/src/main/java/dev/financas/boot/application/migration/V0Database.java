package dev.financas.boot.application.migration;

import java.nio.file.Path;

import dev.financas.boot.domain.migration.V0Data;

/** O banco do app antigo ({@code financas.db}), só para leitura. */
public interface V0Database {

	/**
	 * Lê o cadastro e as transações do banco antigo.
	 *
	 * @throws IllegalArgumentException se o arquivo não existe ou não é um banco do app antigo na
	 *                                  última versão (V16)
	 */
	V0Data read(Path file);
}
