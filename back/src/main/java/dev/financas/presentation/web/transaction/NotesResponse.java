package dev.financas.presentation.web.transaction;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import dev.financas.application.transaction.AttachNotesUseCase;
import dev.financas.domain.rule.Classifier;
import dev.financas.domain.transaction.QuickNote;

/** DTO de saida de {@code POST /api/notes/{period}}. */
public record NotesResponse(List<AttachedNote> attached, List<AmbiguousNote> ambiguous, List<NoteLine> unmatched,
		List<String> invalidLines) {

	/** A linha como o usuario escreveu, ja entendida. */
	public record NoteLine(String line, BigDecimal amount, LocalDate date, String text) {

		static NoteLine from(QuickNote note) {
			return new NoteLine(note.line(), note.amount(), note.date(), note.text());
		}
	}

	public record AttachedNote(NoteLine note, TransactionResponse transaction) {
	}

	public record AmbiguousNote(NoteLine note, List<TransactionResponse> candidates) {
	}

	public static NotesResponse from(AttachNotesUseCase.Result result, Classifier book) {
		return new NotesResponse(
				result.attached()
					.stream()
					.map(a -> new AttachedNote(NoteLine.from(a.note()), TransactionResponse.from(a.transaction(), book)))
					.toList(),
				result.ambiguous()
					.stream()
					.map(a -> new AmbiguousNote(NoteLine.from(a.note()),
							a.candidates().stream().map(t -> TransactionResponse.from(t, book)).toList()))
					.toList(),
				result.unmatched().stream().map(NoteLine::from).toList(), result.invalidLines());
	}
}
