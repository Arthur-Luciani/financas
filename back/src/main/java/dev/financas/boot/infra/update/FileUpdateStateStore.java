package dev.financas.boot.infra.update;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.DateTimeException;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import dev.financas.boot.application.update.UpdateStateStore;
import dev.financas.boot.domain.update.AppVersion;
import dev.financas.boot.domain.update.UpdateRequest;
import dev.financas.boot.domain.update.UpdateResult;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * O pedido e o resultado em arquivos JSON na pasta {@code atualizacao} (ADR-0025, item 8), o
 * contrato com o motor de instalação, que é quem lê o pedido e grava o resultado:
 * <ul>
 * <li>{@code pedido.json}: {@code {"versao": "1.2.0", "pedidoEm": "<instante ISO>"}};
 * <li>{@code resultado.json}: {@code {"ok": true, "versao": "1.2.0", "motivo": null, "pedidoEm": "<o do
 * pedido>", "quando": "<instante ISO>"}}.
 * </ul>
 * Um arquivo ilegível conta como ausente (e vai para o log).
 */
@Component
class FileUpdateStateStore implements UpdateStateStore {

	private static final Logger log = LoggerFactory.getLogger(FileUpdateStateStore.class);

	static final String REQUEST = "pedido.json";

	static final String RESULT = "resultado.json";

	private final Path dir;

	private final JsonMapper json = JsonMapper.builder().build();

	FileUpdateStateStore(UpdateProperties properties) {
		this.dir = properties.stateDir();
	}

	@Override
	public Optional<UpdateRequest> request() {
		return read(REQUEST).flatMap(node -> {
			Optional<AppVersion> version = AppVersion.tryParse(node.path("versao").asString(""));
			Optional<Instant> at = instant(node.path("pedidoEm"));
			if (version.isEmpty() || at.isEmpty()) {
				log.warn("{} sem versão ou instante válidos: ignorado", dir.resolve(REQUEST));
				return Optional.empty();
			}
			return Optional.of(new UpdateRequest(version.get(), at.get()));
		});
	}

	@Override
	public Optional<UpdateResult> result() {
		return read(RESULT).flatMap(node -> {
			Optional<AppVersion> version = AppVersion.tryParse(node.path("versao").asString(""));
			Optional<Instant> finished = instant(node.path("quando"));
			if (version.isEmpty() || finished.isEmpty() || !node.path("ok").isBoolean()) {
				log.warn("{} sem ok, versão ou instante válidos: ignorado", dir.resolve(RESULT));
				return Optional.empty();
			}
			// sem o instante do pedido, não responde a nenhum
			Instant requestedAt = instant(node.path("pedidoEm")).orElse(Instant.EPOCH);
			String reason = node.path("motivo").isString() ? node.path("motivo").asString() : null;
			return Optional.of(node.path("ok").asBoolean()
					? UpdateResult.succeeded(version.get(), requestedAt, finished.get())
					: UpdateResult.failed(version.get(), reason, requestedAt, finished.get()));
		});
	}

	@Override
	public void save(UpdateRequest request) {
		Map<String, Object> body = new LinkedHashMap<>();
		body.put("versao", request.version().toString());
		body.put("pedidoEm", request.requestedAt().toString());
		try {
			Files.createDirectories(dir);
			Path tmp = dir.resolve(REQUEST + ".tmp");
			Files.writeString(tmp, json.writeValueAsString(body), StandardCharsets.UTF_8);
			Files.move(tmp, dir.resolve(REQUEST), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
		}
		catch (IOException e) {
			throw new UncheckedIOException("Não deu para gravar o pedido de atualização em " + dir, e);
		}
	}

	@Override
	public void discard(UpdateRequest request) {
		if (request().filter(request::equals).isEmpty()) {
			return;
		}
		try {
			Files.deleteIfExists(dir.resolve(REQUEST));
		}
		catch (IOException e) {
			log.warn("Não deu para apagar {}: {}", dir.resolve(REQUEST), e.getMessage());
		}
	}

	private Optional<JsonNode> read(String name) {
		Path file = dir.resolve(name);
		try {
			// o PowerShell 5.1 pode gravar com BOM
			String text = Files.readString(file, StandardCharsets.UTF_8).replaceFirst("^﻿", "");
			JsonNode node = json.readTree(text);
			return node != null && node.isObject() ? Optional.of(node) : Optional.empty();
		}
		catch (NoSuchFileException e) {
			return Optional.empty();
		}
		catch (IOException | JacksonException e) {
			log.warn("Não deu para ler {}: {}", file, e.getMessage());
			return Optional.empty();
		}
	}

	private static Optional<Instant> instant(JsonNode node) {
		if (!node.isString()) {
			return Optional.empty();
		}
		try {
			return Optional.of(Instant.parse(node.asString()));
		}
		catch (DateTimeException e) {
			return Optional.empty();
		}
	}
}
