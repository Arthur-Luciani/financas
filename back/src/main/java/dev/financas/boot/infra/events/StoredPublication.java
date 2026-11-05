package dev.financas.boot.infra.events;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import org.springframework.modulith.events.EventPublication.Status;
import org.springframework.modulith.events.core.PublicationTargetIdentifier;
import org.springframework.modulith.events.core.TargetEventPublication;

/** Uma publicação lida da tabela {@code event_publication}. */
final class StoredPublication implements TargetEventPublication {

	private final UUID id;

	private final Object event;

	private final PublicationTargetIdentifier target;

	private final Instant publishedAt;

	private final Instant lastResubmissionDate;

	private final int attempts;

	private Status status;

	private Optional<Instant> completedAt;

	StoredPublication(UUID id, Object event, PublicationTargetIdentifier target, Instant publishedAt,
			Optional<Instant> completedAt, Status status, int attempts, Instant lastResubmissionDate) {
		this.id = id;
		this.event = event;
		this.target = target;
		this.publishedAt = publishedAt;
		this.completedAt = completedAt;
		this.status = status;
		this.attempts = attempts;
		this.lastResubmissionDate = lastResubmissionDate;
	}

	@Override
	public UUID getIdentifier() {
		return id;
	}

	@Override
	public Object getEvent() {
		return event;
	}

	@Override
	public PublicationTargetIdentifier getTargetIdentifier() {
		return target;
	}

	@Override
	public Instant getPublicationDate() {
		return publishedAt;
	}

	@Override
	public Optional<Instant> getCompletionDate() {
		return completedAt;
	}

	@Override
	public void markCompleted(Instant at) {
		this.completedAt = Optional.of(at);
		this.status = Status.COMPLETED;
	}

	@Override
	public Status getStatus() {
		return status;
	}

	@Override
	public Instant getLastResubmissionDate() {
		return lastResubmissionDate;
	}

	@Override
	public int getCompletionAttempts() {
		return attempts;
	}

	@Override
	public boolean equals(Object other) {
		return other instanceof StoredPublication that && id.equals(that.id);
	}

	@Override
	public int hashCode() {
		return id.hashCode();
	}

	@Override
	public String toString() {
		return "Publicação " + id + " (" + target.getValue() + ", " + status + ")";
	}
}
