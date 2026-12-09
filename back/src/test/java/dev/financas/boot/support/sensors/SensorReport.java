package dev.financas.boot.support.sensors;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * O relatório dos sensores do banco (ADR-0052, item 3): junta os achados de todos os sensores da execução, sem repetir
 * o mesmo achado, e reescreve o {@code resumo.md} a cada mudança. Os testes rodam numa JVM só (o Surefire sem
 * {@code forkCount}), então um singleton basta, sem {@code LauncherSessionListener}. O CI põe o arquivo no relatório
 * da execução.
 */
public final class SensorReport {

	/** O arquivo da execução, relativo à pasta do {@code back} (onde o Surefire roda). */
	public static final Path DEFAULT_FILE = Path.of("target", "sensores", "resumo.md");

	private static final SensorReport INSTANCE = new SensorReport(DEFAULT_FILE);

	private final Path file;

	private final Map<String, Set<Finding>> bySensor = new LinkedHashMap<>();

	private final Map<String, String> details = new LinkedHashMap<>();

	public SensorReport(Path file) {
		this.file = file;
	}

	/** O relatório da execução. */
	public static SensorReport instance() {
		return INSTANCE;
	}

	/**
	 * O sensor rodou, com estes achados (pode não ter nenhum): a seção dele entra no relatório, e o arquivo é
	 * reescrito se algo mudou.
	 */
	public synchronized void report(String sensor, List<Finding> findings) {
		boolean changed = !bySensor.containsKey(sensor);
		Set<Finding> known = bySensor.computeIfAbsent(sensor, name -> new LinkedHashSet<>());
		for (Finding finding : findings) {
			if (!finding.sensor().equals(sensor)) {
				throw new IllegalArgumentException("achado de outro sensor: " + finding);
			}
			changed |= known.add(finding);
		}
		if (changed) {
			write();
		}
	}

	/**
	 * Um bloco em Markdown que vai depois dos achados na seção do sensor (a tabela das medidas do sensor de escala); o
	 * novo substitui o anterior. A seção aparece mesmo sem achado.
	 */
	public synchronized void detail(String sensor, String markdown) {
		bySensor.computeIfAbsent(sensor, name -> new LinkedHashSet<>());
		if (!markdown.equals(details.put(sensor, markdown))) {
			write();
		}
	}

	/** Quantos achados distintos o relatório tem. */
	public synchronized int count() {
		return bySensor.values().stream().mapToInt(Set::size).sum();
	}

	/** O texto do relatório, como vai para o arquivo. */
	public synchronized String markdown() {
		StringBuilder text = new StringBuilder();
		int count = count();
		text.append("# Sensores do banco: ")
			.append(count == 0 ? "nenhum achado" : count == 1 ? "1 achado" : count + " achados")
			.append("\n\n")
			.append("Os sensores e a chave de cada um estão no ADR-0052 e em `docs/desenvolvimento.md`, \"Sensores do banco\".\n");
		for (Map.Entry<String, Set<Finding>> section : bySensor.entrySet()) {
			text.append("\n## ").append(section.getKey()).append(" (").append(section.getValue().size()).append(")\n\n");
			text.append("Modo: ").append(modeOf(section.getKey())).append(".\n\n");
			if (section.getValue().isEmpty()) {
				text.append("Nenhum achado.\n");
			}
			for (Finding finding : section.getValue()) {
				text.append("- ").append(finding.line()).append('\n');
			}
			String detail = details.get(section.getKey());
			if (detail != null) {
				text.append('\n').append(detail.strip()).append('\n');
			}
		}
		return text.toString();
	}

	/**
	 * No modo falha, reprova com os achados dados; no modo aviso, não faz nada (eles já estão no relatório).
	 */
	public static void failIfNeeded(SensorMode mode, List<Finding> findings) {
		if (mode == SensorMode.FAIL && !findings.isEmpty()) {
			throw new AssertionError(findings.size() + " achado(s) dos sensores do banco:\n"
					+ findings.stream().map(finding -> "- [" + finding.sensor() + "] " + finding.line())
						.collect(Collectors.joining("\n")));
		}
	}

	/** A chave do sensor; o de nome que a chave não conhece (autoteste) aparece como aviso. */
	private static String modeOf(String sensor) {
		try {
			return SensorMode.of(sensor).label();
		}
		catch (IllegalArgumentException unknown) {
			return SensorMode.WARN.label();
		}
	}

	private void write() {
		try {
			Files.createDirectories(file.toAbsolutePath().getParent());
			Files.writeString(file, markdown(), StandardCharsets.UTF_8);
		}
		catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}

}
