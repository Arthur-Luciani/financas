package dev.financas.boot.infra.runtime;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Stream;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationEnvironmentPreparedEvent;
import org.springframework.context.ApplicationListener;

/**
 * Esvazia o {@code java.io.tmpdir} do serviço a cada subida (ADR-0025, item 5): a DLL do
 * {@code sqlite-jdbc} e as pastas do Tomcat não se acumulam de versão em versão. Só age na pasta de
 * {@code cofre.runtime.tmp-dir}, que o serviço passa igual ao {@code -Djava.io.tmpdir}; vazia, como no
 * desenvolvimento, não mexe em nada.
 *
 * Roda antes de o contexto subir (registrado no {@code META-INF/spring.factories}), quando a DLL
 * ainda não foi extraída. Arquivo preso por outro processo fica e não impede a subida.
 */
public class TmpDirCleaner implements ApplicationListener<ApplicationEnvironmentPreparedEvent> {

	static final String PROPERTY = "cofre.runtime.tmp-dir";

	private static final Logger log = LoggerFactory.getLogger(TmpDirCleaner.class);

	@Override
	public void onApplicationEvent(ApplicationEnvironmentPreparedEvent event) {
		int removed = clean(event.getEnvironment().getProperty(PROPERTY));
		if (removed > 0) {
			log.info("Pasta temporária limpa: {} itens apagados", removed);
		}
	}

	/** Apaga o que está dentro de {@code configured} (nunca a pasta) e devolve quantos itens saíram. */
	static int clean(String configured) {
		if (configured == null || configured.isBlank()) {
			return 0;
		}
		Path dir = Paths.get(configured).toAbsolutePath().normalize();
		if (!Files.isDirectory(dir) || dir.getParent() == null) {
			return 0;
		}
		List<Path> inside;
		try (Stream<Path> tree = Files.walk(dir)) {
			// os mais fundos primeiro, para a pasta já estar vazia quando chegar a vez dela
			inside = tree.filter(path -> !path.equals(dir)).sorted(Comparator.reverseOrder()).toList();
		}
		catch (IOException e) {
			log.warn("Não foi possível listar a pasta temporária {}: {}", dir, e.getMessage());
			return 0;
		}
		int removed = 0;
		for (Path path : inside) {
			try {
				Files.delete(path);
				removed++;
			}
			catch (IOException e) {
				log.debug("Ficou na pasta temporária: {} ({})", path, e.getMessage());
			}
		}
		return removed;
	}
}
