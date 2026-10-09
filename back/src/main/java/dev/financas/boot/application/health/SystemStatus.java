package dev.financas.boot.application.health;

import java.util.Optional;

/** Port: o que o app sabe de si mesmo (versão do build e do banco). */
public interface SystemStatus {

	/** Versão do app, do build ({@code 0.1.0}). */
	String version();

	/** Última migração aplicada ao banco ({@code "1"}), vazio se o banco não tem nenhuma. */
	Optional<String> schemaVersion();
}
