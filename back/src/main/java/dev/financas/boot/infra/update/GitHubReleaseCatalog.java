package dev.financas.boot.infra.update;

import java.io.IOException;
import java.io.StringReader;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Properties;
import java.util.Set;

import org.springframework.stereotype.Component;

import dev.financas.boot.application.update.ReleaseCatalog;
import dev.financas.boot.domain.update.Release;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * As releases pela API do GitHub ({@code GET /repos/<dono>/<repo>/releases}), com o token fino do
 * arquivo (lido a cada consulta: trocar o token não pede reiniciar), {@code User-Agent} e prazo
 * curto. O repositório é privado: sem token, nem pergunta.
 */
@Component
class GitHubReleaseCatalog implements ReleaseCatalog {

	static final String TOKEN_KEY = "githubToken";

	private final UpdateProperties properties;

	private final JsonMapper json = JsonMapper.builder().build();

	private final HttpClient http;

	GitHubReleaseCatalog(UpdateProperties properties) {
		this.properties = properties;
		this.http = HttpClient.newBuilder()
			.connectTimeout(properties.timeout())
			.followRedirects(HttpClient.Redirect.NORMAL)
			.build();
	}

	@Override
	public String tokenLocation() {
		return properties.tokenFile().toString();
	}

	@Override
	public List<Release> releases() {
		String token = token();
		URI uri = URI.create(properties.apiBaseUrl().toString().replaceAll("/+$", "") + "/repos/"
				+ properties.repository() + "/releases?per_page=30");
		HttpRequest request = HttpRequest.newBuilder(uri)
			.header("Accept", "application/vnd.github+json")
			.header("X-GitHub-Api-Version", "2022-11-28")
			.header("User-Agent", "Cofre")
			.header("Authorization", "Bearer " + token)
			.timeout(properties.timeout())
			.GET()
			.build();
		HttpResponse<String> response;
		try {
			response = http.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
		}
		catch (IOException e) {
			throw new CatalogException(CatalogException.Kind.UNAVAILABLE,
					"O GitHub não respondeu: " + e.getClass().getSimpleName(), e);
		}
		catch (InterruptedException e) {
			Thread.currentThread().interrupt();
			throw new CatalogException(CatalogException.Kind.UNAVAILABLE, "A consulta ao GitHub foi interrompida", e);
		}
		return parse(response);
	}

	private List<Release> parse(HttpResponse<String> response) {
		int status = response.statusCode();
		boolean rateLimited = status == 403 && response.body().contains("rate limit");
		if (status == 401 || status == 404 || (status == 403 && !rateLimited)) {
			// 404: o token não enxerga o repositório (privado)
			throw new CatalogException(CatalogException.Kind.TOKEN_REJECTED,
					"O GitHub recusou o token (HTTP " + status + ")");
		}
		if (status != 200) {
			throw new CatalogException(CatalogException.Kind.UNAVAILABLE, "O GitHub respondeu HTTP " + status);
		}
		JsonNode root;
		try {
			root = json.readTree(response.body());
		}
		catch (JacksonException e) {
			throw new CatalogException(CatalogException.Kind.UNAVAILABLE, "O GitHub devolveu uma resposta ilegível", e);
		}
		if (!root.isArray()) {
			throw new CatalogException(CatalogException.Kind.UNAVAILABLE, "O GitHub devolveu algo que não é uma lista");
		}
		List<Release> releases = new ArrayList<>();
		for (JsonNode node : root) {
			String tag = node.path("tag_name").asString("");
			if (tag.isEmpty()) {
				continue;
			}
			Set<String> assets = new HashSet<>();
			for (JsonNode asset : node.path("assets")) {
				String name = asset.path("name").asString("");
				if (!name.isEmpty()) {
					assets.add(name);
				}
			}
			releases.add(new Release(tag, node.path("draft").asBoolean(false), node.path("prerelease").asBoolean(false),
					node.path("body").asString(""), assets));
		}
		return releases;
	}

	private String token() {
		Properties file = new Properties();
		try {
			// o Bloco de Notas e o PowerShell 5.1 gravam com BOM: ele grudaria no nome da chave
			String text = Files.readString(properties.tokenFile(), StandardCharsets.UTF_8).replaceFirst("^﻿", "");
			file.load(new StringReader(text));
		}
		catch (NoSuchFileException e) {
			throw new CatalogException(CatalogException.Kind.NO_TOKEN, "Sem o arquivo do token: " + tokenLocation());
		}
		catch (IOException | IllegalArgumentException e) {
			throw new CatalogException(CatalogException.Kind.NO_TOKEN,
					"Não deu para ler o arquivo do token: " + tokenLocation(), e);
		}
		String token = file.getProperty(TOKEN_KEY, "").strip();
		if (token.isEmpty()) {
			throw new CatalogException(CatalogException.Kind.NO_TOKEN, "Sem " + TOKEN_KEY + " em " + tokenLocation());
		}
		return token;
	}
}
