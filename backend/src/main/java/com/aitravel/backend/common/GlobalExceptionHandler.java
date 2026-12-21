package com.aitravel.backend.common;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import com.aitravel.backend.note.NoteNotFoundException;
import com.aitravel.backend.note.FavoriteNotFoundException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.server.ResponseStatusException;

@RestControllerAdvice
public class GlobalExceptionHandler {

	@ExceptionHandler(ResponseStatusException.class)
	ResponseEntity<ApiError> handleResponseStatus(ResponseStatusException exception) {
		String code = switch (exception.getStatusCode().value()) {
			case 409 -> "SCOPE_UNAVAILABLE";
			case 503 -> "SERVICE_UNAVAILABLE";
			default -> "REQUEST_FAILED";
		};
		return ResponseEntity.status(exception.getStatusCode())
			.body(ApiError.of(code, exception.getReason()));
	}

	@ExceptionHandler(MethodArgumentNotValidException.class)
	ResponseEntity<ApiError> handleValidation(MethodArgumentNotValidException exception) {
		String message = exception.getBindingResult().getFieldErrors().stream()
			.findFirst()
			.map(error -> error.getDefaultMessage())
			.orElse("提交的内容不正确");
		return ResponseEntity.badRequest().body(ApiError.of("VALIDATION_ERROR", message));
	}

	@ExceptionHandler(IllegalArgumentException.class)
	ResponseEntity<ApiError> handleIllegalArgument(IllegalArgumentException exception) {
		return ResponseEntity.badRequest().body(ApiError.of("BAD_REQUEST", exception.getMessage()));
	}

	@ExceptionHandler(NoteNotFoundException.class)
	ResponseEntity<ApiError> handleNoteNotFound(NoteNotFoundException exception) {
		return ResponseEntity.status(HttpStatus.NOT_FOUND)
			.body(ApiError.of("NOTE_NOT_FOUND", exception.getMessage()));
	}

	@ExceptionHandler(FavoriteNotFoundException.class)
	ResponseEntity<ApiError> handleFavoriteNotFound(FavoriteNotFoundException exception) {
		return ResponseEntity.status(HttpStatus.NOT_FOUND)
			.body(ApiError.of("FAVORITE_NOT_FOUND", exception.getMessage()));
	}

	@ExceptionHandler(com.aitravel.backend.travel.TripNotFoundException.class)
	ResponseEntity<ApiError> handleTripNotFound(com.aitravel.backend.travel.TripNotFoundException exception) {
		return ResponseEntity.status(HttpStatus.NOT_FOUND)
			.body(ApiError.of("TRIP_NOT_FOUND", exception.getMessage()));
	}

	@ExceptionHandler(com.aitravel.backend.history.HistoryNotFoundException.class)
	ResponseEntity<ApiError> handleHistoryNotFound(com.aitravel.backend.history.HistoryNotFoundException exception) {
		return ResponseEntity.status(HttpStatus.NOT_FOUND)
			.body(ApiError.of("HISTORY_NOT_FOUND", exception.getMessage()));
	}

	@ExceptionHandler(org.springframework.web.multipart.MaxUploadSizeExceededException.class)
	ResponseEntity<ApiError> handleUploadTooLarge(org.springframework.web.multipart.MaxUploadSizeExceededException exception) {
		return ResponseEntity.badRequest().body(ApiError.of("UPLOAD_TOO_LARGE", "图片大小不能超过 5MB"));
	}
}
