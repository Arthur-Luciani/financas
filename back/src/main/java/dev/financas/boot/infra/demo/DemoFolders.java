package dev.financas.boot.infra.demo;

import java.io.IOException;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;

/** As pastas dos dados reais que a demonstração nunca toca, e a comparação de caminhos (links e maiúsculas). */
final class DemoFolders {

	private DemoFolders() {
	}

	/** O {@code ~/.financas}, o {@code %ProgramData%\Domus} e as de {@code extra} (separadas por vírgula). */
	static List<Path> protectedDirs(Path userHome, String programData, String extra) {
		List<Path> dirs = new ArrayList<>();
		dirs.add(absolute(userHome.resolve(".financas")));
		if (programData != null && !programData.isBlank()) {
			dirs.add(absolute(Paths.get(programData).resolve("Domus")));
		}
		if (extra != null) {
			for (String item : extra.split(",", -1)) {
				if (!item.isBlank()) {
					dirs.add(absolute(Paths.get(item.strip())));
				}
			}
		}
		return dirs;
	}

	static Path absolute(Path path) {
		Path normalized = path.toAbsolutePath().normalize();
		try {
			return normalized.toRealPath();
		}
		catch (IOException e) {
			// ainda não existe: resolve o que existe (links) e acrescenta o resto
			Path parent = normalized.getParent();
			return parent == null ? normalized : absolute(parent).resolve(normalized.getFileName());
		}
	}
}
