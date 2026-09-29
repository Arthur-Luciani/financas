package dev.financas.presentation.web;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.data.jdbc.repository.config.EnableJdbcRepositories;

/**
 * Entry point HTTP: API REST + a SPA Angular empacotada em {@code static/}.
 *
 * {@code @EnableJdbcRepositories} e explicito porque a auto-configuracao so escaneia
 * repositorios Spring Data JDBC no pacote desta classe ({@code presentation.web}), nao em
 * {@code infra.*} (mesmo motivo do drum-coach).
 */
@SpringBootApplication(scanBasePackages = { "dev.financas.domain", "dev.financas.application", "dev.financas.infra",
		"dev.financas.presentation.web" })
@EnableJdbcRepositories(basePackages = "dev.financas.infra")
public class WebApplication {

	public static void main(String[] args) {
		SpringApplication.run(WebApplication.class, args);
	}
}
