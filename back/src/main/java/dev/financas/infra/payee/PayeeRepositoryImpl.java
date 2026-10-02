package dev.financas.infra.payee;

import java.util.List;
import java.util.Optional;
import java.util.stream.StreamSupport;

import org.springframework.stereotype.Repository;

import dev.financas.application.payee.PayeeRepository;
import dev.financas.domain.payee.Payee;

/** Implementacao do port {@link PayeeRepository} via Spring Data JDBC. */
@Repository("jdbcPayeeRepository")
class PayeeRepositoryImpl implements PayeeRepository {

	private final SpringDataPayeeRepository jdbcRepository;

	PayeeRepositoryImpl(SpringDataPayeeRepository jdbcRepository) {
		this.jdbcRepository = jdbcRepository;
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
