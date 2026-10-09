package dev.financas.boot.web;

import java.util.List;
import java.util.NoSuchElementException;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

import dev.financas.history.application.UndoConflictException;
import dev.financas.history.web.BatchView;

/**
 * As respostas de erro da API do app novo, num formato só: {@code {"code": "...", "message": "..."}},
 * com a mensagem em português. O domínio lança {@link IllegalArgumentException} para entrada
 * inválida (400) e {@link IllegalStateException} para estado que não permite (409), já com a
 * mensagem para o usuário.
 */
@RestControllerAdvice
public class ApiErrorHandler {

	private static final Logger log = LoggerFactory.getLogger(ApiErrorHandler.class);

	@ExceptionHandler({ IllegalArgumentException.class, NullPointerException.class })
	ResponseEntity<ApiError> invalid(RuntimeException e) {
		return error(HttpStatus.BAD_REQUEST, ErrorCode.INVALID, e.getMessage());
	}

	@ExceptionHandler({ HttpMessageNotReadableException.class, MethodArgumentTypeMismatchException.class,
			MissingServletRequestParameterException.class })
	ResponseEntity<ApiError> unreadable(Exception e) {
		log.debug("Requisição ilegível", e);
		return error(HttpStatus.BAD_REQUEST, ErrorCode.INVALID, "Requisição com campo ausente ou em formato inválido");
	}

	@ExceptionHandler(NoSuchElementException.class)
	ResponseEntity<ApiError> notFound(NoSuchElementException e) {
		return error(HttpStatus.NOT_FOUND, ErrorCode.NOT_FOUND, e.getMessage());
	}

	/** Desfazer com conflito: a mensagem e os lotes posteriores a desfazer antes. */
	@ExceptionHandler(UndoConflictException.class)
	ResponseEntity<UndoConflict> undoConflict(UndoConflictException e) {
		return ResponseEntity.status(HttpStatus.CONFLICT)
			.body(new UndoConflict(ErrorCode.UNDO_CONFLICT, e.getMessage(),
					e.later().stream().map(BatchView::of).toList()));
	}

	@ExceptionHandler(IllegalStateException.class)
	ResponseEntity<ApiError> conflict(IllegalStateException e) {
		return error(HttpStatus.CONFLICT, ErrorCode.CONFLICT, e.getMessage());
	}

	/**
	 * Restrição do banco (a rede de segurança, como o nome único sem caixa): 409. Outro erro de
	 * banco continua sendo 500.
	 */
	@ExceptionHandler(DataAccessException.class)
	ResponseEntity<ApiError> database(DataAccessException e) {
		if (String.valueOf(e.getMessage()).contains("SQLITE_CONSTRAINT")) {
			log.warn("Restrição do banco", e);
			return error(HttpStatus.CONFLICT, ErrorCode.CONFLICT, "A gravação conflita com dados já gravados");
		}
		throw e;
	}

	private static ResponseEntity<ApiError> error(HttpStatus status, ErrorCode code, String message) {
		return ResponseEntity.status(status).body(new ApiError(code, message));
	}

	/** Os códigos de erro da API. */
	public enum ErrorCode {
		/** Entrada inválida (400). */
		INVALID,
		/** O recurso não existe (404). */
		NOT_FOUND,
		/** O estado não permite (409). */
		CONFLICT,
		/** O lote não pode ser desfeito: algo dele mudou depois (409, com os lotes). */
		UNDO_CONFLICT
	}

	public record ApiError(ErrorCode code, String message) {
	}

	public record UndoConflict(ErrorCode code, String message, List<BatchView> conflicts) {
	}
}
