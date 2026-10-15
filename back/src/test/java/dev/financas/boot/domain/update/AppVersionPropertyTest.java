package dev.financas.boot.domain.update;

import static org.assertj.core.api.Assertions.assertThat;

import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.constraints.IntRange;

/** A ordem das versões é a dos números, e o texto volta à mesma versão. */
class AppVersionPropertyTest {

	@Property
	void theTextReadsBackTheSameVersion(@ForAll @IntRange(max = 999) int major, @ForAll @IntRange(max = 999) int minor,
			@ForAll @IntRange(max = 999) int patch) {
		AppVersion version = new AppVersion(major, minor, patch);

		assertThat(AppVersion.parse(version.toString())).isEqualTo(version);
		assertThat(AppVersion.parse(version.tag())).isEqualTo(version);
	}

	@Property
	void theOrderIsAntisymmetricAndMatchesEquality(@ForAll @IntRange(max = 20) int a1, @ForAll @IntRange(max = 20) int a2,
			@ForAll @IntRange(max = 20) int a3, @ForAll @IntRange(max = 20) int b1, @ForAll @IntRange(max = 20) int b2,
			@ForAll @IntRange(max = 20) int b3) {
		AppVersion a = new AppVersion(a1, a2, a3);
		AppVersion b = new AppVersion(b1, b2, b3);

		assertThat(Integer.signum(a.compareTo(b))).isEqualTo(-Integer.signum(b.compareTo(a)));
		assertThat(a.compareTo(b) == 0).isEqualTo(a.equals(b));
	}
}
