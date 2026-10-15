package dev.financas.boot.application.access;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Optional;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

/** Só um endereço HTTPS vira QR: o celular abre o Cofre pelo {@code tailscale serve}, nunca em HTTP. */
class GetAccessUseCaseTest {

	@ParameterizedTest
	@ValueSource(strings = { "https://pc.tailnet.ts.net:7320", " https://pc.tailnet.ts.net:7320 " })
	void anHttpsAddressIsThePhoneAddress(String configured) {
		GetAccessUseCase useCase = new GetAccessUseCase(() -> Optional.ofNullable(configured));

		assertThat(useCase.get().tailnetUrl()).isEqualTo("https://pc.tailnet.ts.net:7320");
	}

	@ParameterizedTest
	@NullAndEmptySource
	@ValueSource(strings = { "  ", "http://pc.tailnet.ts.net:7320", "pc.tailnet.ts.net", "https://" })
	void anythingElseMeansNoPhoneAddress(String configured) {
		GetAccessUseCase useCase = new GetAccessUseCase(() -> Optional.ofNullable(configured));

		assertThat(useCase.get().tailnetUrl()).isNull();
	}
}
