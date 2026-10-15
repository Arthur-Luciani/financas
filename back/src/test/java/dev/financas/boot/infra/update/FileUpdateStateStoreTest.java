package dev.financas.boot.infra.update;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import dev.financas.boot.application.update.ReleaseCatalog.CatalogException;
import dev.financas.boot.domain.update.AppVersion;
import dev.financas.boot.domain.update.UpdateRequest;
import dev.financas.boot.domain.update.UpdateResult;

/**
 * Os arquivos que o motor de instalação (PowerShell 5.1) lê e grava: com ou sem BOM, e o que
 * faltar ou vier torto conta como ausente.
 */
class FileUpdateStateStoreTest {

	@TempDir
	Path dir;

	private UpdateProperties properties() {
		return new UpdateProperties(true, "dono/repo", dir.resolve("atualizacao.properties"),
				URI.create("http://127.0.0.1:9"), "", "schtasks", dir, "App-Setup-", Duration.ofSeconds(1));
	}

	@Test
	void theRequestGoesAndComesBack() {
		FileUpdateStateStore store = new FileUpdateStateStore(properties());
		UpdateRequest request = new UpdateRequest(AppVersion.parse("1.2.0"), Instant.parse("2026-10-15T12:00:00.123Z"));

		store.save(request);

		assertThat(store.request()).contains(request);
		assertThat(dir.resolve("pedido.json.tmp")).doesNotExist();
	}

	@Test
	void discardsOnlyTheSameRequest() {
		FileUpdateStateStore store = new FileUpdateStateStore(properties());
		UpdateRequest request = new UpdateRequest(AppVersion.parse("1.2.0"), Instant.parse("2026-10-15T12:00:00Z"));
		store.save(request);

		store.discard(new UpdateRequest(AppVersion.parse("1.2.0"), Instant.parse("2026-10-15T12:05:00Z")));
		assertThat(store.request()).contains(request);

		store.discard(request);
		assertThat(store.request()).isEmpty();
	}

	@Test
	void readsTheResultWrittenWithABom() throws IOException {
		Files.writeString(dir.resolve("resultado.json"), "﻿{\"ok\":false,\"versao\":\"1.2.0\",\"motivo\":\"Não subiu.\","
				+ "\"pedidoEm\":\"2026-10-15T12:00:00.123Z\",\"quando\":\"2026-10-15T12:01:30Z\"}", StandardCharsets.UTF_8);

		UpdateResult result = new FileUpdateStateStore(properties()).result().orElseThrow();

		assertThat(result.succeeded()).isFalse();
		assertThat(result.reason()).contains("Não subiu.");
		assertThat(result.requestedAt()).isEqualTo(Instant.parse("2026-10-15T12:00:00.123Z"));
	}

	@Test
	void aResultWithoutTheRequestInstantAnswersNoRequest() throws IOException {
		Files.writeString(dir.resolve("resultado.json"),
				"{\"ok\":true,\"versao\":\"1.2.0\",\"quando\":\"2026-10-15T12:01:30Z\"}");

		UpdateResult result = new FileUpdateStateStore(properties()).result().orElseThrow();

		assertThat(result.requestedAt()).isEqualTo(Instant.EPOCH);
	}

	@Test
	void aBrokenFileIsAbsent() throws IOException {
		Files.writeString(dir.resolve("pedido.json"), "{\"versao\":\"nova\"}");
		Files.writeString(dir.resolve("resultado.json"), "{");

		FileUpdateStateStore store = new FileUpdateStateStore(properties());

		assertThat(store.request()).isEmpty();
		assertThat(store.result()).isEmpty();
	}

	@Test
	void theTokenFileMayHaveABom() throws IOException {
		Files.writeString(dir.resolve("atualizacao.properties"), "﻿githubToken=abc\n", StandardCharsets.UTF_8);

		// o token é lido (e só então o GitHub, fechado, não responde)
		assertThatThrownBy(() -> new GitHubReleaseCatalog(properties()).releases()).isInstanceOf(CatalogException.class)
			.extracting(e -> ((CatalogException) e).kind())
			.isEqualTo(CatalogException.Kind.UNAVAILABLE);
	}

	@Test
	void anEmptyTokenIsNoToken() throws IOException {
		Files.writeString(dir.resolve("atualizacao.properties"), "githubToken=\n");

		assertThatThrownBy(() -> new GitHubReleaseCatalog(properties()).releases()).isInstanceOf(CatalogException.class)
			.extracting(e -> ((CatalogException) e).kind())
			.isEqualTo(CatalogException.Kind.NO_TOKEN);
	}
}
