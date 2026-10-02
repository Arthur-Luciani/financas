package dev.financas.application.payee;

import java.util.List;
import java.util.Optional;

import dev.financas.domain.payee.Payee;
import dev.financas.domain.payee.PayeeBook;

/** Port de persistencia de {@link Payee}, implementado por {@code infra.payee}. */
public interface PayeeRepository {

	Payee save(Payee payee);

	Optional<Payee> findById(long id);

	/** O favorecido que tem este nome do extrato (chave normalizada). */
	Optional<Payee> findByKey(String key);

	List<Payee> findAll();

	void deleteById(long id);

	/**
	 * Grava o favorecido com o id que ele ja tem, recriando-o se nao existe mais (desfazer
	 * uma juncao ou um cadastro apagado, ADR-0010).
	 */
	Payee restore(Payee payee);

	/** Todos os favorecidos, indexados pelos nomes do extrato. */
	default PayeeBook book() {
		return PayeeBook.of(findAll());
	}
}
