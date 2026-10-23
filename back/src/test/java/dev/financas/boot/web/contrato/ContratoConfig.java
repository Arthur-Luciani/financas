package dev.financas.boot.web.contrato;

import java.lang.reflect.AnnotatedParameterizedType;
import java.lang.reflect.RecordComponent;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.jspecify.annotations.Nullable;
import org.springdoc.core.customizers.OpenApiCustomizer;
import org.springdoc.core.utils.SpringDocUtils;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.oas.models.media.JsonSchema;
import dev.financas.classification.web.correction.CorrectionRequest;
import tools.jackson.databind.JsonNode;

/**
 * Acerta o esquema que o springdoc gera dos records de {@code web/} (ADR-0032), sem anotação de esquema em
 * produção: o que o springdoc não sabe dos records, o teste lê deles.
 *
 * <ul>
 * <li>Todo componente de um record é {@code required} (o Jackson sempre o escreve). O que o record marca
 * {@link Nullable} aceita {@code null}; nos corpos em {@link #OMISSIBLE}, além disso, pode faltar.</li>
 * <li>Sem o servidor {@code http://localhost:<porta>}, que muda a cada execução.</li>
 * <li>O {@code JsonNode} (o payload de um registro de origem) é qualquer JSON.</li>
 * </ul>
 */
@TestConfiguration(proxyBeanMethods = false)
public class ContratoConfig {

	/**
	 * Os corpos em que o campo ausente é diferente de {@code null} (a correção: ausente não muda, {@code null}
	 * limpa). Nos demais, o front manda todas as chaves, com {@code null} onde não há valor.
	 */
	private static final Set<String> OMISSIBLE = Set.of(CorrectionRequest.class.getName());

	static {
		SpringDocUtils.getConfig().replaceWithSchema(JsonNode.class, new Schema<>());
	}

	@Bean
	OpenApiCustomizer contrato() {
		return openApi -> {
			openApi.setServers(null);
			Map<String, Schema<?>> schemas = schemasOf(openApi);
			schemas.forEach((name, schema) -> describe(name, schema, OMISSIBLE.contains(name)));
		};
	}

	@SuppressWarnings({ "unchecked", "rawtypes" })
	private static Map<String, Schema<?>> schemasOf(OpenAPI openApi) {
		return (Map) openApi.getComponents().getSchemas();
	}

	@SuppressWarnings({ "unchecked", "rawtypes" })
	private static Map<String, Schema<?>> properties(Schema<?> schema) {
		return (Map) schema.getProperties();
	}

	private static void describe(String name, Schema<?> schema, boolean input) {
		Class<?> type = recordNamed(name);
		if (type == null || schema.getProperties() == null) {
			return;
		}
		Map<String, Schema<?>> properties = properties(schema);
		List<String> required = new ArrayList<>();
		for (RecordComponent component : type.getRecordComponents()) {
			Schema<?> property = properties.get(component.getName());
			if (property == null) {
				continue;
			}
			if (component.getAnnotatedType() instanceof AnnotatedParameterizedType list
					&& list.getAnnotatedActualTypeArguments()[0].isAnnotationPresent(Nullable.class)
					&& property.getItems() != null) {
				property.setItems(orNull(property.getItems()));
			}
			if (component.getAnnotatedType().isAnnotationPresent(Nullable.class)) {
				properties.put(component.getName(), orNull(property));
				if (!input) {
					required.add(component.getName());
				}
			}
			else {
				required.add(component.getName());
			}
		}
		schema.setRequired(required.isEmpty() ? null : required);
	}

	/** O record de que o springdoc tirou o esquema (o nome é o completo; os aninhados vêm com ponto). */
	private static Class<?> recordNamed(String name) {
		String candidate = name;
		while (true) {
			try {
				Class<?> type = Class.forName(candidate);
				return type.isRecord() ? type : null;
			}
			catch (ClassNotFoundException e) {
				int dot = candidate.lastIndexOf('.');
				if (dot < 0) {
					return null;
				}
				candidate = candidate.substring(0, dot) + '$' + candidate.substring(dot + 1);
			}
		}
	}

	/** {@code T} ou {@code null}. */
	private static Schema<?> orNull(Schema<?> property) {
		Schema<?> nul = new JsonSchema();
		nul.addType("null");
		Schema<?> either = new JsonSchema();
		either.addOneOfItem(property);
		either.addOneOfItem(nul);
		return either;
	}
}
