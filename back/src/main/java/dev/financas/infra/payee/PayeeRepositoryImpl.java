package dev.financas.infra.payee;

import java.util.List;
import java.util.Optional;
import java.util.stream.StreamSupport;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import dev.financas.application.payee.PayeeRepository;
import dev.financas.domain.payee.Payee;

/** Implementacao do port {@link PayeeRepository} via Spring Data JDBC. */
@Repository("jdbcPayeeRepository")
class PayeeRepositoryImpl implements PayeeRepository {

	private final SpringDataPayeeRepository jdbcRepository;
	private final JdbcClient jdbc;

	PayeeRepositoryImpl(SpringDataPayeeRepository jdbcRepository, JdbcClient jdbc) {
		this.jdbcRepository = jdbcRepository;
		this.jdbc = jdbc;
	}

	/**
	 * O Spring Data JDBC trata um agregado com id como atualizacao; para recriar com o mesmo
	 * id, insere a linha do favorecido antes e deixa o save gravar os nomes e as regras.
	 */
	@Override
	public Payee restore(Payee payee) {
		if (!jdbcRepository.existsById(payee.id())) {
			jdbc.sql("INSERT INTO payee (id, is_self, created_at, updated_at) VALUES (:id, 0, :at, :at)")
				.param("id", payee.id())
				.param("at", payee.createdAt().toString())
				.update();
		}
		return save(payee);
	}

	@Override
	public Payee save(Payee payee) {
		return jdbcRepository.save(PayeeEntity.from(payee)).toDomain();
	}

	@Override
	public Optional<Payee> findById(long id) {
		return jdbcRepository.findById(id).map(PayeeEntity::toDomain);
	}

	@Override
	public Optional<Payee> findByKey(String key) {
		return jdbcRepository.findIdByKey(key).flatMap(this::findById);
	}

	@Override
	public List<Payee> findAll() {
		return StreamSupport.stream(jdbcRepository.findAll().spliterator(), false).map(PayeeEntity::toDomain).toList();
	}

	@Override
	public void deleteById(long id) {
		jdbcRepository.deleteById(id);
	}
}
