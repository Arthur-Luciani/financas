package dev.financas.boot.domain.update;

import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * Que versão oferecer (ADR-0025, item 8): a mais nova acima da atual entre as releases publicadas
 * (sem rascunho nem pré-release) que já têm o instalador e o SHA256 dele anexados; o job do
 * instalador termina minutos depois da release, e até lá ela não conta. As notas juntam as releases
 * acima da atual até a oferecida, da mais nova para a mais velha.
 *
 * @param installerPrefix o começo do nome do instalador ({@code App-Setup-}), seguido da tag e de
 *                        {@code .exe}
 */
public record ReleaseSelection(String installerPrefix) {

	public ReleaseSelection {
		Objects.requireNonNull(installerPrefix, "installerPrefix");
	}

	public record VersionNotes(AppVersion version, List<ReleaseNotes.Section> sections) {

		public VersionNotes {
			sections = List.copyOf(sections);
		}
	}

	public record Offer(AppVersion version, List<VersionNotes> notes) {

		public Offer {
			notes = List.copyOf(notes);
		}
	}

	/** O nome do instalador da versão: {@code App-Setup-v1.2.3.exe}. */
	public String installerName(AppVersion version) {
		return installerPrefix + version.tag() + ".exe";
	}

	public Optional<Offer> choose(AppVersion current, List<Release> releases) {
		Optional<AppVersion> newest = releases.stream()
			.filter(this::installable)
			.map(release -> AppVersion.parse(release.tag()))
			.filter(version -> version.compareTo(current) > 0)
			.max(Comparator.naturalOrder());
		return newest.map(target -> new Offer(target, notes(releases, current, target)));
	}

	/**
	 * Se há uma release publicada acima da atual que ainda não tem o instalador anexado (o job dele
	 * termina minutos depois da release): a lista vale pouco tempo, para ela aparecer logo.
	 */
	public boolean pending(AppVersion current, List<Release> releases) {
		return releases.stream()
			.filter(release -> !release.draft() && !release.prerelease() && !installable(release))
			.flatMap(release -> AppVersion.tryParse(release.tag()).stream())
			.anyMatch(version -> version.compareTo(current) > 0);
	}

	private List<VersionNotes> notes(List<Release> releases, AppVersion current, AppVersion target) {
		return releases.stream()
			.filter(release -> !release.draft() && !release.prerelease())
			.flatMap(release -> AppVersion.tryParse(release.tag())
				.map(version -> new VersionNotes(version, ReleaseNotes.parse(release.body())))
				.stream())
			.filter(notes -> notes.version().compareTo(current) > 0 && notes.version().compareTo(target) <= 0)
			.sorted(Comparator.comparing(VersionNotes::version).reversed())
			.toList();
	}

	private boolean installable(Release release) {
		if (release.draft() || release.prerelease()) {
			return false;
		}
		return AppVersion.tryParse(release.tag()).map(version -> {
			String installer = installerName(version);
			return release.assets().contains(installer) && release.assets().contains(installer + ".sha256");
		}).orElse(false);
	}
}
