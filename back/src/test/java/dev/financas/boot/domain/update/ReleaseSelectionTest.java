package dev.financas.boot.domain.update;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Optional;
import java.util.Set;

import org.junit.jupiter.api.Test;

import dev.financas.boot.domain.update.ReleaseSelection.Offer;
import dev.financas.boot.domain.update.ReleaseSelection.VersionNotes;

class ReleaseSelectionTest {

	private static final ReleaseSelection SELECTION = new ReleaseSelection("App-Setup-");

	private static Release release(String tag) {
		return new Release(tag, false, false, "### Features\n\n* em " + tag + "\n",
				Set.of("App-Setup-" + tag + ".exe", "App-Setup-" + tag + ".exe.sha256", "app.jar"));
	}

	private static Optional<Offer> choose(String current, Release... releases) {
		return SELECTION.choose(AppVersion.parse(current), List.of(releases));
	}

	@Test
	void theNewestAboveTheCurrentIsTheOffer() {
		Optional<Offer> offer = choose("1.1.0", release("v1.0.0"), release("v1.2.0"), release("v1.1.1"));

		assertThat(offer).map(Offer::version).contains(AppVersion.parse("1.2.0"));
	}

	@Test
	void theNotesGatherTheReleasesAboveTheCurrentNewestFirst() {
		Offer offer = choose("1.1.0", release("v1.1.0"), release("v1.1.1"), release("v1.2.0"), release("v1.0.0"))
			.orElseThrow();

		assertThat(offer.notes()).extracting(VersionNotes::version)
			.containsExactly(AppVersion.parse("1.2.0"), AppVersion.parse("1.1.1"));
		assertThat(offer.notes().getFirst().sections().getFirst().items()).containsExactly("em v1.2.0");
	}

	@Test
	void nothingAboveTheCurrentIsNoOffer() {
		assertThat(choose("1.2.0", release("v1.2.0"), release("v1.1.0"))).isEmpty();
		assertThat(choose("1.2.0")).isEmpty();
	}

	@Test
	void aReleaseWithoutTheInstallerAndItsChecksumIsIgnored() {
		Release noInstaller = new Release("v1.3.0", false, false, "", Set.of("app.jar"));
		Release noChecksum = new Release("v1.4.0", false, false, "", Set.of("App-Setup-v1.4.0.exe"));
		Release otherVersion = new Release("v1.5.0", false, false, "",
				Set.of("App-Setup-v1.4.0.exe", "App-Setup-v1.4.0.exe.sha256"));

		assertThat(choose("1.2.0", noInstaller, noChecksum, otherVersion)).isEmpty();
	}

	@Test
	void anIgnoredReleaseStillLendsItsNotesToTheOffer() {
		// a 1.3.0 saiu sem o instalador, mas a 1.4.0 traz o que ela mudou
		Release noInstaller = new Release("v1.3.0", false, false, "* da 1.3.0\n", Set.of());

		Offer offer = choose("1.2.0", noInstaller, release("v1.4.0")).orElseThrow();

		assertThat(offer.notes()).extracting(VersionNotes::version)
			.containsExactly(AppVersion.parse("1.4.0"), AppVersion.parse("1.3.0"));
	}

	@Test
	void aNewerReleaseStillWithoutTheInstallerIsPending() {
		Release waiting = new Release("v1.4.0", false, false, "", Set.of("app.jar"));

		assertThat(SELECTION.pending(AppVersion.parse("1.2.0"), List.of(release("v1.3.0"), waiting))).isTrue();
		assertThat(SELECTION.pending(AppVersion.parse("1.2.0"), List.of(release("v1.3.0")))).isFalse();
		// abaixo da atual, ou pré-release, não espera nada
		assertThat(SELECTION.pending(AppVersion.parse("1.5.0"), List.of(waiting))).isFalse();
		assertThat(SELECTION.pending(AppVersion.parse("1.2.0"),
				List.of(new Release("v1.4.0", false, true, "", Set.of())))).isFalse();
	}

	@Test
	void draftsPreReleasesAndOddTagsAreIgnored() {
		Release draft = new Release("v1.3.0", true, false, "", release("v1.3.0").assets());
		Release pre = new Release("v1.4.0", false, true, "", release("v1.4.0").assets());
		Release odd = new Release("nightly", false, false, "",
				Set.of("App-Setup-nightly.exe", "App-Setup-nightly.exe.sha256"));

		assertThat(choose("1.2.0", draft, pre, odd)).isEmpty();
	}

	@Test
	void draftsAndPrereleasesDoNotLendNotes() {
		Release draft = new Release("v1.3.0", true, false, "* rascunho\n", Set.of());
		Release prerelease = new Release("v1.3.1", false, true, "* prévia\n", Set.of());

		Offer offer = choose("1.2.0", draft, prerelease, release("v1.4.0")).orElseThrow();

		assertThat(offer.notes()).extracting(VersionNotes::version).containsExactly(AppVersion.parse("1.4.0"));
	}

	@Test
	void aReleaseIsPendingOnlyWhenItIsAboveTheCurrentOneAndStillHasNoInstaller() {
		Release sameVersion = new Release("v1.2.0", false, false, "", Set.of("app.jar"));
		Release newerWithoutInstaller = new Release("v1.3.0", false, false, "", Set.of("app.jar"));
		AppVersion current = AppVersion.parse("1.2.0");

		assertThat(SELECTION.pending(current, List.of(sameVersion))).isFalse();
		assertThat(SELECTION.pending(current, List.of(newerWithoutInstaller))).isTrue();
		assertThat(SELECTION.pending(current, List.of(release("v1.3.0")))).as("já tem o instalador").isFalse();
		assertThat(SELECTION.pending(current, List.of())).isFalse();
	}
}
