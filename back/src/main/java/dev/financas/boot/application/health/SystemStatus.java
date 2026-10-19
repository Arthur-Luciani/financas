package dev.financas.boot.application.health;

import java.util.Optional;

/** Port: o que o app sabe de si mesmo (versão do build e do banco, memória). */
public interface SystemStatus {

	/** Versão do app, do build ({@code 0.1.0}). */
	String version();

	/** Última migração aplicada ao banco ({@code "1"}), vazio se o banco não tem nenhuma. */
	Optional<String> schemaVersion();

	/** A pasta dos dados do Cofre que está rodando (a do banco), absoluta. */
	String dataDir();

	/** Memória da JVM em uso (heap e fora dela), em MB arredondados. */
	long memoryMb();
}
