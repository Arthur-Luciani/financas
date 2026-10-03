package dev.financas.presentation.web.transaction;

import java.time.YearMonth;

import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import dev.financas.application.rule.GetClassifierUseCase;
import dev.financas.application.transaction.AttachNotesUseCase;
import dev.financas.application.transaction.SetNoteUseCase;

/** Adapter HTTP das anotacoes rapidas. */
@RestController
public class NoteController {

	private final AttachNotesUseCase attachNotesUseCase;
	private final SetNoteUseCase setNoteUseCase;
	private final GetClassifierUseCase getClassifierUseCase;

	public NoteController(AttachNotesUseCase attachNotesUseCase, SetNoteUseCase setNoteUseCase,
			GetClassifierUseCase getClassifierUseCase) {
		this.attachNotesUseCase = attachNotesUseCase;
		this.setNoteUseCase = setNoteUseCase;
		this.getClassifierUseCase = getClassifierUseCase;
	}

	/** Associa as anotacoes coladas ({@code {"text": "390 aula de bateria\n..."}}) as transacoes do mes. */
	@PostMapping("/api/notes/{period}")
	public NotesResponse attach(@PathVariable YearMonth period, @RequestBody NotesRequest request) {
		return NotesResponse.from(attachNotesUseCase.execute(period, request.text()), getClassifierUseCase.execute());
	}

	/** Define a anotacao de uma transacao ({@code {"note": "..."}}; vazia remove). */
	@PutMapping("/api/transactions/{id}/note")
	public TransactionResponse setNote(@PathVariable long id, @RequestBody SetNoteRequest request) {
		return TransactionResponse.from(setNoteUseCase.execute(id, request.note()), getClassifierUseCase.execute());
	}

	public record NotesRequest(String text) {
	}

	public record SetNoteRequest(String note) {
	}
}
