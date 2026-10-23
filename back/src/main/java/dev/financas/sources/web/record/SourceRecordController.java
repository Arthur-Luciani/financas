package dev.financas.sources.web.record;

import java.time.Instant;
import java.util.List;

import org.jspecify.annotations.Nullable;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import dev.financas.sources.application.record.SourceRecordsUseCase;
import dev.financas.sources.domain.record.RecordKind;
import dev.financas.sources.domain.record.SourceRecord;

/** Os registros de origem de um lançamento: "como veio do banco", na sidebar. */
@RestController
class SourceRecordController {

	private final SourceRecordsUseCase records;

	private final JsonMapper json;

	SourceRecordController(SourceRecordsUseCase records, JsonMapper json) {
		this.records = records;
		this.json = json;
	}

	@GetMapping("/api/entries/{id}/source-records")
	List<SourceRecordView> ofEntry(@PathVariable long id) {
		return records.ofEntry(id).stream().map(this::view).toList();
	}

	private SourceRecordView view(SourceRecord record) {
		return new SourceRecordView(record.id(), record.connectionId(), record.kind(), record.externalId(),
				record.providerId(), record.receivedAt(), json.readTree(record.payload()));
	}

	/** @param payload o JSON como a fonte mandou */
	record SourceRecordView(long id, long connectionId, RecordKind kind, String externalId, @Nullable String providerId,
			Instant receivedAt, JsonNode payload) {
	}
}
