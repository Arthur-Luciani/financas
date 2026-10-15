package dev.financas.boot.infra.update;

import java.net.URI;
import java.nio.file.Path;
import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * {@code cofre.update.*}: atualizar pelo app (ADR-0025, item 8). O serviço instalado liga e passa
 * as pastas e a tarefa na linha de comando (o motor de instalação monta a partir do manifesto); o
 * desenvolvimento e os testes ficam desligados.
 *
 * @param enabled         consulta as releases
 * @param repository      {@code dono/repositório} das releases
 * @param tokenFile       o {@code .properties} com o {@code githubToken} (o token fino, só leitura)
 * @param apiBaseUrl      a API do GitHub (um servidor local no ensaio e nos testes)
 * @param task            a tarefa agendada que atualiza ({@code \Domus\Cofre\Atualizar}); vazio, sem
 *                        tarefa
 * @param schtasksBin     o {@code schtasks} que dispara a tarefa
 * @param stateDir        onde ficam o {@code pedido.json} e o {@code resultado.json}
 * @param installerPrefix o começo do nome do instalador anexado à release
 * @param timeout         o prazo de cada consulta ao GitHub
 */
@ConfigurationProperties(prefix = "cofre.update")
record UpdateProperties(boolean enabled, String repository, Path tokenFile, URI apiBaseUrl, String task,
		String schtasksBin, Path stateDir, String installerPrefix, Duration timeout) {
}
