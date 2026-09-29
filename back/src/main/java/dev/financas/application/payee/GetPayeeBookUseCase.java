package dev.financas.application.payee;

import org.springframework.stereotype.Component;

import dev.financas.domain.payee.PayeeBook;

/**
 * Caso de uso: o retrato dos favorecidos cadastrados, para as respostas resolverem o nome
 * de cada transacao (nome dado, apelido ou extrato).
 */
@Component
public class GetPayeeBookUseCase {

	private final PayeeRepository payeeRepository;

	public GetPayeeBookUseCase(PayeeRepository payeeRepository) {
		this.payeeRepository = payeeRepository;
	}

	public PayeeBook execute() {
		return payeeRepository.book();
	}
}
