package dev.financas.boot.support.sensors.fixture.application;

import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import dev.financas.boot.support.sensors.fixture.domain.Item;

/**
 * Um repositório de fixture (o pacote tem {@code .application}): os métodos sem parâmetro que devolvem coleção de
 * entidades leem tudo; o filtrado, o que devolve um valor só e o agregado (que não é entidade), não.
 */
public interface WholeListRepository {

	List<Item> names();

	Map<Long, Item> byName();

	Stream<Item> lazily();

	List<Item> named(String name);

	Item first();

	/** Um agregado do banco (GROUP BY): limitado pelo que agrega, não é leitura completa. */
	List<Total> totals();

	/** O total de uma chave: não é entidade do domínio. */
	record Total(String key, long sum) {
	}

}
