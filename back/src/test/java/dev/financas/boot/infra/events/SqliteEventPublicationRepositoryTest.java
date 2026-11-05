package dev.financas.boot.infra.events;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.modulith.events.EventPublication.Status;
import org.springframework.modulith.events.core.EventPublicationRepository.FailedCriteria;
import org.springframework.modulith.events.core.EventSerializer;
import org.springframework.modulith.events.core.PublicationTargetIdentifier;
import org.springframework.modulith.events.core.TargetEventPublication;

import dev.financas.boot.support.TestDatabase;

/** O registro de publicações sobre o banco-modelo do SQLite, sem subir o Spring (ADR-0045). */
class SqliteEventPublicationRepositoryTest {

	record Fato(String nome, long valor) {
	}

	private static final PublicationTargetIdentifier LISTENER = PublicationTargetIdentifier.of("ouvinte");

	private static final Instant AT = Instant.parse("2026-01-02T03:04:05Z");

	private SqliteEventPublicationRepository repository;

	private JdbcClient jdbc;

	@BeforeEach
	void setUp(@TempDir Path dir) {
		jdbc = TestDatabase.copyIn(dir);
		EventSerializer serializer = new EventSerializer() {
			@Override
			public Object serialize(Object event) {
				return TestDatabase.JSON.writeValueAsString(event);
			}

			@Override
			public <T> T deserialize(Object serialized, Class<T> type) {
				return TestDatabase.JSON.readValue((String) serialized, type);
			}
		};
		repository = new SqliteEventPublicationRepository(jdbc, serializer);
	}

	private TargetEventPublication create(Fato fato) {
		return repository.create(TargetEventPublication.of(fato, LISTENER, AT));
	}

	@Test
	void createsAPublicationThatIsFoundAsIncomplete() {
		TargetEventPublication created = create(new Fato("a", 1));

		List<TargetEventPublication> incomplete = repository.findIncompletePublications();

		assertThat(incomplete).hasSize(1);
		TargetEventPublication found = incomplete.get(0);
		assertThat(found.getIdentifier()).isEqualTo(created.getIdentifier());
		assertThat(found.getEvent()).isEqualTo(new Fato("a", 1));
		assertThat(found.getTargetIdentifier()).isEqualTo(LISTENER);
		assertThat(found.getPublicationDate()).isEqualTo(AT);
		assertThat(found.getStatus()).isEqualTo(Status.PUBLISHED);
		assertThat(found.getCompletionDate()).isEmpty();
	}

	@Test
	void marksProcessingThenCompletedAndTheCompletedLeaveTheIncomplete() {
		UUID id = create(new Fato("a", 1)).getIdentifier();

		repository.markProcessing(id);
		assertThat(repository.countByStatus(Status.PROCESSING)).isEqualTo(1);

		List<String> completedListeners = new ArrayList<>();
		repository.whenCompleted(completedListeners::add);
		repository.markCompleted(id, AT.plusSeconds(1));

		assertThat(repository.findIncompletePublications()).isEmpty();
		assertThat(repository.findCompletedPublications()).singleElement()
			.satisfies(p -> assertThat(p.getCompletionDate()).contains(AT.plusSeconds(1)));
		assertThat(completedListeners).containsExactly("ouvinte");
	}

	@Test
	void completesByEventAndTarget() {
		create(new Fato("a", 1));

		repository.markCompleted(new Fato("a", 1), LISTENER, AT.plusSeconds(1));

		assertThat(repository.findIncompletePublications()).isEmpty();
		assertThat(repository.findIncompletePublicationsByEventAndTargetIdentifier(new Fato("a", 1), LISTENER)).isEmpty();
	}

	@Test
	void keepsTheFailureAndTheResubmission() {
		UUID id = create(new Fato("a", 1)).getIdentifier();

		repository.markFailed(id);
		repository.recordFailure(id, "deu errado", false, 0, 1, AT.plusSeconds(60));

		assertThat(repository.findFailedPublications(FailedCriteria.ALL.withPublicationsPublishedBefore(AT.plusSeconds(1))))
			.singleElement()
			.satisfies(p -> assertThat(p.getIdentifier()).isEqualTo(id));
		assertThat(jdbc.sql("SELECT last_error FROM event_publication").query(String.class).single())
			.isEqualTo("deu errado");
		assertThat(repository.due(AT.plusSeconds(59))).isEmpty();
		assertThat(repository.due(AT.plusSeconds(60))).hasSize(1);
		assertThat(repository.earliestRetry()).contains(AT.plusSeconds(60));

		assertThat(repository.markResubmitted(id, AT.plusSeconds(61))).isTrue();

		assertThat(repository.countByStatus(Status.RESUBMITTED)).isEqualTo(1);
		assertThat(repository.earliestRetry()).isEmpty();
		assertThat(repository.takeLastFailureOnThisThread()).contains(id);
		assertThat(repository.takeLastFailureOnThisThread()).isEmpty();
	}

	@Test
	void deletesTheCompletedOnesOnlyBeforeTheDate() {
		UUID old = create(new Fato("velha", 1)).getIdentifier();
		UUID recent = create(new Fato("recente", 2)).getIdentifier();
		UUID open = create(new Fato("aberta", 3)).getIdentifier();
		repository.markCompleted(old, AT);
		repository.markCompleted(recent, AT.plusSeconds(100));

		repository.deleteCompletedPublicationsBefore(AT.plusSeconds(50));

		assertThat(jdbc.sql("SELECT id FROM event_publication ORDER BY publication_date").query(String.class).list())
			.containsExactlyInAnyOrder(recent.toString(), open.toString());

		repository.deleteCompletedPublications();

		assertThat(jdbc.sql("SELECT id FROM event_publication").query(String.class).list()).containsExactly(open.toString());

		repository.deletePublications(List.of(open));

		assertThat(jdbc.sql("SELECT COUNT(*) FROM event_publication").query(Integer.class).single()).isZero();
	}
}
