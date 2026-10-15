package dev.financas.boot.domain.update;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import org.junit.jupiter.api.Test;

import dev.financas.boot.domain.update.ReleaseNotes.Section;

/** As notas do release-please, sem links, hashes e o cabeçalho com a data, e com as seções em português. */
class ReleaseNotesTest {

	private static final String BODY = """
			## [1.1.0](https://github.com/dono/repo/compare/v1.0.0...v1.1.0) (2026-10-15)


			### Features

			* Cofre como serviço do Windows (I1) ([#19](https://github.com/dono/repo/issues/19)) ([933dc32](https://github.com/dono/repo/commit/933dc3227fbd045a74e23491aed44281d633f19c))
			* **front:** instalador e [bandeja](https://example.com) do Cofre (I2) ([#21](https://github.com/dono/repo/issues/21)) ([67b75a6](https://github.com/dono/repo/commit/67b75a6))


			### Bug Fixes

			* ensaio paralelo não derruba mais a instalação real ([#50](https://github.com/dono/repo/issues/50)) ([445cffc](https://github.com/dono/repo/commit/445cffc))
			""";

	@Test
	void keepsTheItemsOfEachSectionWithoutLinksOrHashes() {
		assertThat(ReleaseNotes.parse(BODY)).containsExactly(
				new Section("Novidades",
						List.of("Cofre como serviço do Windows (I1)", "front: instalador e bandeja do Cofre (I2)")),
				new Section("Correções", List.of("ensaio paralelo não derruba mais a instalação real")));
	}

	@Test
	void anUnknownSectionKeepsItsTitle() {
		assertThat(ReleaseNotes.parse("### Documentation\n\n* manual novo\n"))
			.containsExactly(new Section("Documentation", List.of("manual novo")));
	}

	@Test
	void itemsBeforeAnySectionGoUnderAnUntitledOne() {
		assertThat(ReleaseNotes.parse("- algo mudou\r\n- outra coisa\r\n"))
			.containsExactly(new Section("", List.of("algo mudou", "outra coisa")));
	}

	@Test
	void anEmptyBodyHasNoNotes() {
		assertThat(ReleaseNotes.parse(null)).isEmpty();
		assertThat(ReleaseNotes.parse("## [1.0.0](x) (2026-10-12)\n")).isEmpty();
		assertThat(ReleaseNotes.parse("### Features\n\n")).isEmpty();
	}
}
