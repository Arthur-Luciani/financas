package dev.financas.boot.infra.update;

import java.io.IOException;
import java.nio.charset.Charset;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.TimeUnit;

import org.springframework.stereotype.Component;

import dev.financas.boot.application.update.UpdateLauncher;

/**
 * Dispara a tarefa com {@code schtasks /run /tn <tarefa>}. A tarefa roda como SYSTEM, fora da árvore
 * de processos do serviço (que o WinSW mata ao parar); a conta do serviço pode dispará-la pela ACE
 * que o instalador põe na tarefa (ADR-0025, item 8).
 */
@Component
class SchtasksUpdateLauncher implements UpdateLauncher {

	static final long TIMEOUT_SECONDS = 30;

	private final UpdateProperties properties;

	SchtasksUpdateLauncher(UpdateProperties properties) {
		this.properties = properties;
	}

	@Override
	public boolean available() {
		return properties.task() != null && !properties.task().isBlank();
	}

	@Override
	public void launch() {
		if (!available()) {
			throw new IllegalStateException("sem a tarefa de atualização");
		}
		Path output = null;
		try {
			// a saída vai para um arquivo: ler o pipe antes de esperar travaria sem prazo
			output = Files.createTempFile("schtasks-", ".txt");
			Process process = new ProcessBuilder(properties.schtasksBin(), "/run", "/tn", properties.task())
				.redirectErrorStream(true)
				.redirectOutput(output.toFile())
				.start();
			if (!process.waitFor(TIMEOUT_SECONDS, TimeUnit.SECONDS)) {
				process.destroyForcibly();
				throw new IllegalStateException("o schtasks não respondeu em " + TIMEOUT_SECONDS + " s");
			}
			if (process.exitValue() != 0) {
				String text = new String(Files.readAllBytes(output),
						Charset.forName(System.getProperty("native.encoding", "UTF-8")))
					.strip();
				throw new IllegalStateException("o schtasks terminou com o código " + process.exitValue()
						+ (text.isEmpty() ? "" : " (" + text + ")"));
			}
		}
		catch (IOException e) {
			throw new IllegalStateException("não deu para rodar o schtasks: " + e.getMessage(), e);
		}
		catch (InterruptedException e) {
			Thread.currentThread().interrupt();
			throw new IllegalStateException("interrompido esperando o schtasks", e);
		}
		finally {
			if (output != null) {
				try {
					Files.deleteIfExists(output);
				}
				catch (IOException e) {
					// fica no tmp do serviço, que é limpo a cada subida
				}
			}
		}
	}
}
