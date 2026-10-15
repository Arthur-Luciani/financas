package dev.financas.boot.domain.update;

import java.util.Comparator;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * A versão do app ({@code 1.2.3}), comparada pelos números. A tag da release é ela com um {@code v}
 * na frente ({@code v1.2.3}).
 */
public record AppVersion(int major, int minor, int patch) implements Comparable<AppVersion> {

	private static final Pattern FORMAT = Pattern.compile("v?(\\d{1,9})\\.(\\d{1,9})\\.(\\d{1,9})");

	private static final Comparator<AppVersion> ORDER = Comparator.comparingInt(AppVersion::major)
		.thenComparingInt(AppVersion::minor)
		.thenComparingInt(AppVersion::patch);

	public AppVersion {
		if (major < 0 || minor < 0 || patch < 0) {
			throw new IllegalArgumentException("Versão com número negativo: " + major + "." + minor + "." + patch);
		}
	}

	/** A versão de {@code 1.2.3} ou {@code v1.2.3}; vazio para o resto ({@code dev}, {@code 1.2}…). */
	public static Optional<AppVersion> tryParse(String text) {
		if (text == null) {
			return Optional.empty();
		}
		Matcher matcher = FORMAT.matcher(text.strip());
		if (!matcher.matches()) {
			return Optional.empty();
		}
		return Optional.of(new AppVersion(Integer.parseInt(matcher.group(1)), Integer.parseInt(matcher.group(2)),
				Integer.parseInt(matcher.group(3))));
	}

	public static AppVersion parse(String text) {
		return tryParse(text).orElseThrow(() -> new IllegalArgumentException("Versão inválida: " + text));
	}

	/** A tag da release: {@code v1.2.3}. */
	public String tag() {
		return "v" + this;
	}

	@Override
	public int compareTo(AppVersion other) {
		return ORDER.compare(this, other);
	}

	@Override
	public String toString() {
		return major + "." + minor + "." + patch;
	}
}
