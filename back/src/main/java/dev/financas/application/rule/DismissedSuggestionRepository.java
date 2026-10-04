package dev.financas.application.rule;

import java.util.Set;

/**
 * Port das sugestoes de regra que o usuario pediu para nao ver de novo (pela assinatura,
 * ADR-0012, item 7), implementado por {@code infra.rule}.
 */
public interface DismissedSuggestionRepository {

	Set<String> findAll();

	void add(String signature);
}
