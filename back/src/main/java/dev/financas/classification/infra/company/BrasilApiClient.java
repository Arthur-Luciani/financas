package dev.financas.classification.infra.company;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

import dev.financas.classification.application.company.CompanyRegistry;

/**
 * O cliente da BrasilAPI (ADR-0041): {@code GET {base-url}/api/cnpj/v1/{cnpj}}, sem chave. Só o CNPJ sai da máquina.
 * Faz uma pausa ({@code cofre.cnpj.pause}) entre uma consulta e a seguinte. O perfil {@code demo} não o tem: lá
 * responde um registro fictício, sem rede.
 */
@Component
@Profile("!demo")
public class BrasilApiClient implements CompanyRegistry {

	private final URI baseUrl;

	private final Duration pause;

	private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();

	private final BrasilApiTranslator translator = new BrasilApiTranslator();

	private long lastEnd = -1;

	public BrasilApiClient(@Value("${cofre.cnpj.base-url:https://brasilapi.com.br}") URI baseUrl,
			@Value("${cofre.cnpj.pause:PT2S}") Duration pause) {
		this.baseUrl = baseUrl;
		this.pause = pause;
	}

	@Override
	public synchronized Lookup lookup(String cnpj) {
		try {
			if (lastEnd >= 0 && !pause.isZero()) {
				long wait = pause.toNanos() - (System.nanoTime() - lastEnd);
				if (wait > 0) {
					Thread.sleep(Duration.ofNanos(wait));
				}
			}
			HttpRequest request = HttpRequest
				.newBuilder(URI.create(baseUrl.toString().replaceAll("/+$", "") + "/api/cnpj/v1/" + cnpj))
				.header("User-Agent", "Cofre (app pessoal de financas)")
				.header("Accept", "application/json")
				.timeout(Duration.ofSeconds(20))
				.GET()
				.build();
			HttpResponse<String> response = http.send(request, HttpResponse.BodyHandlers.ofString());
			lastEnd = System.nanoTime();
			return translator.translate(cnpj, response.statusCode(), response.body());
		}
		catch (IOException e) {
			return new Lookup.Unavailable("sem resposta da BrasilAPI (" + e.getClass().getSimpleName() + ")");
		}
		catch (InterruptedException e) {
			Thread.currentThread().interrupt();
			return new Lookup.Unavailable("a consulta foi interrompida");
		}
	}
}
