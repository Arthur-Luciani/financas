package dev.financas.boot.support;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;

import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.jdbc.core.simple.JdbcClient;

import dev.financas.boot.CofreApplication;

/**
 * Um contexto do app para as propriedades jqwik que passam pelos casos de uso: uma cópia do
 * banco-modelo numa pasta temporária, sem HTTP, sem agendador e sem nada da máquina (as mesmas
 * propriedades do {@link FlowTest}). Um por classe: cada tentativa acrescenta ao que as anteriores
 * gravaram.
 */
public final class PropertyContext implements AutoCloseable {

	private final Path dir;

	private final ConfigurableApplicationContext context;

	private PropertyContext(Path dir, ConfigurableApplicationContext context) {
		this.dir = dir;
		this.context = context;
	}

	public static PropertyContext start() throws Exception {
		Path dir = Files.createTempDirectory("cofre-propriedade-");
		Path db = TemplateDatabase.copyTo(dir);
		// como argumentos, não como propriedades padrão: essas perdem para o cofre.yml, e o contexto
		// abriria o banco de verdade em ~/.financas
		ConfigurableApplicationContext context = new SpringApplicationBuilder(CofreApplication.class)
			.properties(CofreApplication.CONFIG)
			.run("--cofre.data.db-path=" + db, "--server.port=0", "--logging.level.root=WARN",
					"--" + FlowTest.NO_SYNC, "--" + FlowTest.NO_CREDENTIALS_FILE, "--" + FlowTest.NO_CLIENT_ID,
					"--" + FlowTest.NO_CLIENT_SECRET, "--" + FlowTest.NO_PLUGGY, "--" + FlowTest.NO_DAILY_BACKUP,
					"--" + FlowTest.NO_UPDATE, "--" + FlowTest.NO_UPDATE_TOKEN, "--" + FlowTest.NO_UPDATE_TASK,
					"--" + FlowTest.NO_UPDATE_STATE, "--" + FlowTest.NO_GITHUB, "--" + FlowTest.NO_CNPJ, "--" + FlowTest.NO_EMAIL,
					"--" + FlowTest.NO_OLLAMA, "--" + FlowTest.NO_BRASILAPI);
		String opened = context.getBean(JdbcClient.class)
			.sql("PRAGMA database_list")
			.query((rs, i) -> rs.getString("file"))
			.list()
			.getFirst();
		if (!Path.of(opened).equals(db)) {
			context.close();
			throw new IllegalStateException("O teste abriu " + opened + " em vez da cópia " + db);
		}
		return new PropertyContext(dir, context);
	}

	public <T> T bean(Class<T> type) {
		return context.getBean(type);
	}

	@Override
	public void close() throws IOException {
		context.close();
		try (var files = Files.walk(dir)) {
			files.sorted(Comparator.reverseOrder()).forEach(path -> path.toFile().delete());
		}
	}
}
