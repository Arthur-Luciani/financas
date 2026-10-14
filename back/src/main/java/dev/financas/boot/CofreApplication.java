package dev.financas.boot;

import java.io.FileDescriptor;
import java.io.FileOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;

import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.data.jdbc.repository.config.EnableJdbcRepositories;

import dev.financas.boot.infra.config.DatabaseCheck;

/**
 * Entrada do Cofre: o livro em partida dobrada (ADR-0014), com os contextos do ADR-0015.
 *
 * Lê a configuração do {@code cofre.yml} (nome que vem da reescrita lado a lado, quando o
 * {@code application.yml} era do app antigo). {@code @EnableJdbcRepositories} é explícito porque a
 * autoconfiguração só procuraria repositórios no pacote desta classe, não nos {@code infra} de cada
 * contexto.
 */
@SpringBootApplication(scanBasePackages = { "dev.financas.ledger", "dev.financas.classification",
		"dev.financas.sources", "dev.financas.insights", "dev.financas.history", "dev.financas.boot" })
@EnableJdbcRepositories(basePackages = { "dev.financas.ledger.infra", "dev.financas.classification.infra",
		"dev.financas.sources.infra", "dev.financas.insights.infra", "dev.financas.history.infra",
		"dev.financas.boot.infra" })
public class CofreApplication {

	/** A configuração do Cofre: {@code cofre.yml}. */
	public static final String CONFIG = "spring.config.name=cofre";

	public static void main(String[] args) {
		if (args.length == 2 && DatabaseCheck.COMMAND.equals(args[0])) {
			// o motor do instalador conferindo um banco, sem subir o Cofre; em UTF-8, que é como o motor
			// lê (redirecionada, a saída padrão do Java sairia no cp1252 do Windows)
			PrintStream out = new PrintStream(new FileOutputStream(FileDescriptor.out), true, StandardCharsets.UTF_8);
			System.exit(DatabaseCheck.run(Path.of(args[1]), out));
		}
		new SpringApplicationBuilder(CofreApplication.class).properties(CONFIG).run(args);
	}
}
