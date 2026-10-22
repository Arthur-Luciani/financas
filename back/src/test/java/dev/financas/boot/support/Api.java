package dev.financas.boot.support;

import java.util.Map;

import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.web.client.RestClient;

import tools.jackson.databind.JsonNode;

/**
 * A API do Cofre nos testes de fluxo: devolve o status e o corpo em JSON, sem lançar exceção nas
 * respostas de erro, para o teste conferir o formato de erro também.
 */
public final class Api {

	private final RestClient client;

	Api(RestClient client) {
		this.client = client;
	}

	public Response get(String uri, Object... variables) {
		return exchange(HttpMethod.GET, null, uri, variables);
	}

	public Response post(Object body, String uri, Object... variables) {
		return exchange(HttpMethod.POST, body, uri, variables);
	}

	public Response patch(Object body, String uri, Object... variables) {
		return exchange(HttpMethod.PATCH, body, uri, variables);
	}

	public Response put(Object body, String uri, Object... variables) {
		return exchange(HttpMethod.PUT, body, uri, variables);
	}

	public Response delete(String uri, Object... variables) {
		return exchange(HttpMethod.DELETE, null, uri, variables);
	}

	private Response exchange(HttpMethod method, Object body, String uri, Object... variables) {
		RestClient.RequestBodySpec spec = client.method(method).uri(uri, variables);
		if (body != null) {
			spec.contentType(MediaType.APPLICATION_JSON).body(body);
		}
		else if (HttpMethod.POST.equals(method)) {
			spec.contentType(MediaType.APPLICATION_JSON).body(Map.of());
		}
		return spec.exchange((request, response) -> new Response(response.getStatusCode().value(),
				response.bodyTo(JsonNode.class)));
	}

	/** Uma resposta: o status e o corpo. */
	public record Response(int status, JsonNode body) {

		/** O corpo de uma resposta que tinha de dar certo. */
		public JsonNode ok() {
			if (status / 100 != 2) {
				throw new AssertionError("Esperava sucesso e veio " + status + ": " + body);
			}
			return body;
		}
	}
}
