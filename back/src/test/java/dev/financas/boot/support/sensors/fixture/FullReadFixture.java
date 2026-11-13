package dev.financas.boot.support.sensors.fixture;

import java.util.List;

import dev.financas.classification.application.payee.PayeeRepository;
import dev.financas.classification.domain.payee.Payee;

/** Lê o cadastro inteiro para usar um item: a fixture que o sensor de leitura completa aponta. */
public class FullReadFixture {

	private final PayeeRepository payees;

	public FullReadFixture(PayeeRepository payees) {
		this.payees = payees;
	}

	public boolean anyNamed(String name) {
		List<Payee> all = payees.findAll();
		return all.stream().anyMatch(payee -> name.equals(payee.nickname()));
	}

}
