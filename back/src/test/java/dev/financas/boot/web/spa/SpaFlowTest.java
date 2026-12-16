package dev.financas.boot.web.spa;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.MediaType;

import dev.financas.boot.support.Api;
import dev.financas.boot.support.FlowTest;

/**
 * O Cofre serve a SPA: as rotas do Angular (F5, link direto) caem no {@code index.html}, sempre
 * sem cache, e a API continua respondendo 404 no formato dela. O {@code index.html} dos testes está
 * em {@code src/test/resources/static}, para o teste não depender do build do front, junto com os
 * arquivos do app instalável (ADR-0023, item 1): o service worker e o manifest sem cache, a API sem
 * guardar nada.
 */
class SpaFlowTest extends FlowTest {

	@ParameterizedTest
	@ValueSource(strings = { "/", "/contas", "/inicio", "/conta", "/mes/2026-08", "/revisar/2026-08/12", "/sistema", "/celular",
			"/aprendido", "/aprendido/regras", "/favorecidos" })
	void angularRoutesFallBackToTheIndexWithoutCache(String path) {
		Page page = get(path);

		assertThat(page.status()).isEqualTo(200);
		assertThat(page.contentType()).isNotNull();
		assertThat(MediaType.parseMediaType(page.contentType()).isCompatibleWith(MediaType.TEXT_HTML)).isTrue();
		assertThat(page.body()).contains("<app-root>");
		assertThat(page.cacheControl()).isEqualTo("no-cache");
	}

	@ParameterizedTest
	@ValueSource(strings = { "/ngsw-worker.js", "/ngsw.json", "/safety-worker.js", "/manifest.webmanifest" })
	void installableShellFilesAreNeverCached(String path) {
		Page page = get(path);

		assertThat(page.status()).isEqualTo(200);
		assertThat(page.cacheControl()).isEqualTo("no-cache");
	}

	@Test
	void manifestHasItsOwnMediaType() {
		Page page = get("/manifest.webmanifest");

		assertThat(page.contentType()).isNotNull();
		assertThat(MediaType.parseMediaType(page.contentType()).isCompatibleWith(MediaType.parseMediaType("application/manifest+json")))
			.isTrue();
	}

	@Test
	void hashedFilesKeepTheBrowserCache() {
		Page page = get("/main-TESTE123.js");

		assertThat(page.status()).isEqualTo(200);
		assertThat(page.cacheControl()).isNull();
	}

	@Test
	void apiIsNeverStored() {
		Page page = get("/api/health");

		assertThat(page.status()).isEqualTo(200);
		assertThat(page.cacheControl()).isEqualTo("no-store");
	}

	@Test
	void apiErrorsAreNeverStoredEither() {
		Page page = get("/api/nada");

		assertThat(page.status()).isEqualTo(404);
		assertThat(page.cacheControl()).isEqualTo("no-store");
	}

	@Test
	void unknownApiRouteIsStillTheApiNotFound() {
		Api.Response response = api().get("/api/nada");

		assertThat(response.status()).isEqualTo(404);
		assertThat(response.body().get("code").asString()).isEqualTo("NOT_FOUND");
	}

	@Test
	void missingFileIsNotForwardedToTheIndex() {
		Page page = get("/nada.js");

		assertThat(page.status()).isEqualTo(404);
		assertThat(page.body()).doesNotContain("<app-root>");
	}

	private Page get(String path) {
		return client().get()
			.uri(path)
			.exchange((request, response) -> new Page(response.getStatusCode().value(),
					response.getHeaders().getFirst("Content-Type"), response.getHeaders().getCacheControl(),
					response.bodyTo(String.class)));
	}

	private record Page(int status, String contentType, String cacheControl, String body) {
	}
}
