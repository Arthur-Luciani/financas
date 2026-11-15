package dev.financas.boot.support.sensors.fixture.application;

import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

/**
 * Um port de fixture (o pacote tem {@code .application}): os métodos sem parâmetro que devolvem coleção leem tudo, o
 * filtrado e o que devolve um valor só, não.
 */
public interface WholeListPort {

	List<String> names();

	Map<String, String> byName();

	Stream<String> lazily();

	List<String> named(String name);

	String first();

}
