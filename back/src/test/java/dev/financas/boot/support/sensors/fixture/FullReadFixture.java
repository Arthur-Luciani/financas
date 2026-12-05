package dev.financas.boot.support.sensors.fixture;

import java.util.List;

import dev.financas.boot.support.sensors.fixture.application.WholeListRepository;
import dev.financas.classification.application.payee.PayeeRepository;
import dev.financas.classification.domain.payee.Payee;

/** Lê o cadastro inteiro para usar um item: a fixture que o sensor de leitura completa aponta. */
public class FullReadFixture {

	private final PayeeRepository payees;

	private final WholeListRepository port;

	public FullReadFixture(PayeeRepository payees, WholeListRepository port) {
		this.payees = payees;
		this.port = port;
	}

	public boolean anyNamed(String name) {
		List<Payee> all = payees.findAll();
		return all.stream().anyMatch(payee -> name.equals(payee.nickname()));
	}

	/** Os três métodos sem parâmetro que devolvem coleção: lista, mapa e fluxo. */
	public int everything() {
		return port.names().size() + port.byName().size() + (int) port.lazily().count();
	}

	/** O que não é leitura completa: o filtrado, o que devolve um valor só e o agregado. */
	public int limited(String name) {
		return port.named(name).size() + port.first().name().length() + port.totals().size();
	}

}
