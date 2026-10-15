package dev.financas.boot.domain.update;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

class AppVersionTest {

	@Test
	void readsTheVersionWithOrWithoutTheV() {
		assertThat(AppVersion.parse("1.2.3")).isEqualTo(new AppVersion(1, 2, 3));
		assertThat(AppVersion.parse("v1.2.3")).isEqualTo(new AppVersion(1, 2, 3));
	}

	@Test
	void printsWithoutTheVAndTheTagWithIt() {
		AppVersion version = new AppVersion(1, 10, 0);

		assertThat(version).hasToString("1.10.0");
		assertThat(version.tag()).isEqualTo("v1.10.0");
	}

	@Test
	void comparesNumbersNotText() {
		assertThat(AppVersion.parse("1.10.0")).isGreaterThan(AppVersion.parse("1.9.9"));
		assertThat(AppVersion.parse("2.0.0")).isGreaterThan(AppVersion.parse("1.99.99"));
		assertThat(AppVersion.parse("1.2.10")).isGreaterThan(AppVersion.parse("1.2.9"));
	}

	@Test
	void whatIsNotAVersionIsEmpty() {
		assertThat(AppVersion.tryParse("dev")).isEmpty();
		assertThat(AppVersion.tryParse("1.2")).isEmpty();
		assertThat(AppVersion.tryParse("1.2.3-SNAPSHOT")).isEmpty();
		assertThat(AppVersion.tryParse(null)).isEmpty();
		assertThatThrownBy(() -> AppVersion.parse("v1")).isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	void numbersAreNotNegative() {
		assertThatThrownBy(() -> new AppVersion(1, -1, 0)).isInstanceOf(IllegalArgumentException.class);
	}
}
