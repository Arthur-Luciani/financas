package dev.financas.presentation.web;

import java.util.List;
import java.util.NoSuchElementException;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import dev.financas.application.history.ChangeHistory;
import dev.financas.application.history.UndoConflictException;
import dev.financas.application.statement.UnreadableStatementException;

/**
 * Traduz excecoes de dominio/aplicacao em respostas HTTP com corpo
 * {@code {"message": "..."}}, em vez de um 500 opaco.
 */
@RestControllerAdvice
public class GlobalExceptionHandler {

	@ExceptionHandler({ NullPointerException.class, IllegalArgumentException.class })
	public ResponseEntity<ErrorResponse> handleValidation(RuntimeException e) {
		return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(new ErrorResponse(e.getMessage()));
	}

	/** Arquivo que nao e um extrato reconhecido. */
	@ExceptionHandler(UnreadableStatementException.class)
	public ResponseEntity<ErrorResponse> handleUnreadable(UnreadableStatementException e) {
		return ResponseEntity.status(HttpStatus.UNPROCESSABLE_CONTENT).body(new ErrorResponse(e.getMessage()));
	}

	@ExceptionHandler(NoSuchElementException.class)
	public ResponseEntity<ErrorResponse> handleNotFound(NoSuchElementException e) {
		return ResponseEntity.status(HttpStatus.NOT_FOUND).body(new ErrorResponse(e.getMessage()));
	}

	/** Desfazer com conflito: a mensagem e os lotes posteriores a desfazer antes. */
	@ExceptionHandler(UndoConflictException.class)
	public ResponseEntity<UndoConflictResponse> handleUndoConflict(UndoConflictException e) {
		return ResponseEntity.status(HttpStatus.CONFLICT).body(new UndoConflictResponse(e.getMessage(), e.later()));
	}

	@ExceptionHandler(IllegalStateException.class)
	public ResponseEntity<ErrorResponse> handleConflict(IllegalStateException e) {
		return ResponseEntity.status(HttpStatus.CONFLICT).body(new ErrorResponse(e.getMessage()));
	}

	public record UndoConflictResponse(String message, List<ChangeHistory.BatchSummary> conflicts) {
	}

	/** Corpo de erro simples: {@code {"message": "..."}}. */
	public record ErrorResponse(String message) {
	}
}
