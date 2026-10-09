package dev.financas.boot;

import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.data.jdbc.repository.config.EnableJdbcRepositories;

/**
 * Entrada do app novo (ADR-0015): o livro em partida dobrada, lado a lado com o app atual até o
 * corte (R7).
 *
 * Varre só os pacotes novos, e lê a própria configuração ({@code cofre.yml}) no lugar do
 * {@code application.yml}, que é do app atual. {@code @EnableJdbcRepositories} é explícito porque
 * a autoconfiguração só procuraria repositórios no pacote desta classe, não nos {@code infra} de
 * cada contexto.
 */
@SpringBootApplication(scanBasePackages = { "dev.financas.ledger", "dev.financas.classification",
		"dev.financas.sources", "dev.financas.insights", "dev.financas.history", "dev.financas.boot" })
@EnableJdbcRepositories(basePackages = { "dev.financas.ledger.infra", "dev.financas.classification.infra",
		"dev.financas.sources.infra", "dev.financas.insights.infra", "dev.financas.history.infra",
		"dev.financas.boot.infra" })
public class CofreApplication {

	/** Configuração própria do app novo: {@code cofre.yml} em vez do {@code application.yml}. */
	public static final String CONFIG = "spring.config.name=cofre";

	public static void main(String[] args) {
		new SpringApplicationBuilder(CofreApplication.class).properties(CONFIG).run(args);
	}
}
