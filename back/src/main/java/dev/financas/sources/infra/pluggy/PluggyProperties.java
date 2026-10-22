package dev.financas.sources.infra.pluggy;

import java.net.URI;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Configuração do Pluggy ({@code cofre.pluggy} no {@code cofre.yml}). As credenciais vêm de
 * {@code client-id}/{@code client-secret} (no {@code cofre.yml}, das variáveis de ambiente
 * {@code PLUGGY_CLIENT_ID}/{@code PLUGGY_CLIENT_SECRET}) ou, sem elas, do arquivo
 * {@code ~/.financas/pluggy.properties} ({@code clientId}, {@code clientSecret} e, opcionais,
 * {@code itemId} e {@code since}). Nunca do banco nem do repositório.
 *
 * @param itemId o item a conectar na subida, se não estiver no arquivo; vazio = nenhum
 * @param since  o início do histórico ({@code yyyy-MM-dd}), se não estiver no arquivo; vazio = o que a
 *               fonte libera (12 meses)
 * @param sync   a sincronização na subida e periódica
 */
@ConfigurationProperties(prefix = "cofre.pluggy")
public record PluggyProperties(URI baseUrl, String clientId, String clientSecret, String credentialsFile,
		String itemId, String since, Sync sync) {

	public PluggyProperties {
		if (baseUrl == null) {
			baseUrl = URI.create("https://api.pluggy.ai");
		}
		if (credentialsFile == null || credentialsFile.isBlank()) {
			credentialsFile = Paths.get(System.getProperty("user.home"), ".financas", "pluggy.properties").toString();
		}
		if (sync == null) {
			sync = new Sync(true, null, null);
		}
	}

	public Path credentialsPath() {
		return Paths.get(credentialsFile);
	}

	/**
	 * A configuração do agendador de sincronização.
	 *
	 * @param enabled      liga a sincronização na subida e a verificação periódica
	 * @param interval     de quanto em quanto tempo verificar se o Pluggy atualizou (padrão: 1 h)
	 * @param initialDelay quanto esperar depois da subida (padrão: 10 s)
	 */
	public record Sync(boolean enabled, Duration interval, Duration initialDelay) {

		public Sync {
			if (interval == null) {
				interval = Duration.ofHours(1);
			}
			if (initialDelay == null) {
				initialDelay = Duration.ofSeconds(10);
			}
		}
	}
}
