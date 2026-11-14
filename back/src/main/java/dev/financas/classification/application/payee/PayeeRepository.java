package dev.financas.classification.application.payee;

import java.util.Collection;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.Optional;

import dev.financas.classification.domain.payee.Payee;
import dev.financas.classification.domain.payee.PayeeIdentifier;
import dev.financas.classification.domain.payee.Payees;

/** Port dos favorecidos, com os identificadores. */
public interface PayeeRepository {

	List<Payee> findAll();

	/** O cadastro inteiro, indexado pelos identificadores. */
	default Payees payees() {
		return new Payees(findAll());
	}

	Optional<Payee> findById(long id);

	/** Os favorecidos donos de algum destes identificadores (ADR-0052, item 6: limitado pelas chaves). */
	List<Payee> findOwners(Collection<PayeeIdentifier> identifiers);

	/** Os favorecidos com estes ids (os que não existem mais não vêm). */
	List<Payee> findByIds(Collection<Long> ids);

	/**
	 * O favorecido com esse id.
	 *
	 * @throws NoSuchElementException se não existe
	 */
	default Payee findExisting(long id) {
		return findById(id).orElseThrow(() -> new NoSuchElementException("O favorecido " + id + " não existe"));
	}

	/**
	 * Grava: sem id, cria; com id, atualiza (ou recria com esse id, ao desfazer). Os identificadores
	 * são trocados pelos do favorecido.
	 *
	 * @return o favorecido como ficou gravado
	 */
	Payee save(Payee payee);

	/** Apaga o favorecido e os identificadores dele. */
	void delete(long id);
}
