package dev.financas.boot.infra.update;

import java.io.IOException;
import java.nio.charset.Charset;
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
		ProcessBuilder builder = new ProcessBuilder(properties.schtasksBin(), "/run", "/tn", properties.task())
			.redirectErrorStream(true);
		try {
			Process process = builder.start();
			byte[] output = process.getInputStream().readAllBytes();
			if (!process.waitFor(30, TimeUnit.SECONDS)) {
				process.destroyForcibly();
				throw new IllegalStateException("o schtasks não respondeu em 30 s");
			}
			if (process.exitValue() != 0) {
				String text = new String(output, Charset.forName(System.getProperty("native.encoding", "UTF-8")))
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
	}
}
