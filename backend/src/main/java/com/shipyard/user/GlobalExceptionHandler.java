package com.shipyard.user;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import com.shipyard.workspace.WorkspaceAccessDeniedException;
import com.shipyard.workspace.WorkspaceNotFoundException;

@RestControllerAdvice
public class GlobalExceptionHandler {

	@ExceptionHandler(EmailAlreadyExistsException.class)
	public ResponseEntity<ApiError> handleEmailAlreadyExists(EmailAlreadyExistsException exception) {
		return ResponseEntity.status(HttpStatus.CONFLICT)
				.body(new ApiError(exception.getMessage()));
	}

	@ExceptionHandler(MethodArgumentNotValidException.class)
	public ResponseEntity<ApiError> handleValidationFailure(MethodArgumentNotValidException exception) {
		String message = exception.getBindingResult().getFieldErrors().stream()
				.findFirst()
				.map(error -> error.getField() + ": " + error.getDefaultMessage())
				.orElse("Request validation failed.");

		return ResponseEntity.badRequest().body(new ApiError(message));
	}

	@ExceptionHandler(InvalidCredentialsException.class)
	public ResponseEntity<ApiError> handleInvalidCredentials(
			InvalidCredentialsException exception) {
		return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
				.body(new ApiError(exception.getMessage()));
	}

	@ExceptionHandler(LoginRateLimitExceededException.class)
	public ResponseEntity<ApiError> handleLoginRateLimitExceeded(
			LoginRateLimitExceededException exception) {
		return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS)
				.body(new ApiError(exception.getMessage()));
	}

	@ExceptionHandler(AuthenticatedUserNotFoundException.class)
	public ResponseEntity<ApiError> handleAuthenticatedUserNotFound(
			AuthenticatedUserNotFoundException exception) {
		return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
				.body(new ApiError(exception.getMessage()));
	}

	@ExceptionHandler(WorkspaceNotFoundException.class)
	public ResponseEntity<ApiError> handleWorkspaceNotFound(WorkspaceNotFoundException exception) {
		return ResponseEntity.status(HttpStatus.NOT_FOUND)
				.body(new ApiError(exception.getMessage()));
	}

	@ExceptionHandler(WorkspaceAccessDeniedException.class)
	public ResponseEntity<ApiError> handleWorkspaceAccessDenied(
			WorkspaceAccessDeniedException exception) {
		return ResponseEntity.status(HttpStatus.FORBIDDEN)
				.body(new ApiError(exception.getMessage()));
	}

	public record ApiError(String message) {
	}
}
