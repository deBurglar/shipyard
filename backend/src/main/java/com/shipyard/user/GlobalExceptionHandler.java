package com.shipyard.user;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import com.shipyard.workspace.WorkspaceAccessDeniedException;
import com.shipyard.workspace.WorkspaceInvitationAlreadyAcceptedException;
import com.shipyard.workspace.WorkspaceInvitationAlreadyPendingException;
import com.shipyard.workspace.WorkspaceInvitationExpiredException;
import com.shipyard.workspace.WorkspaceInvitationNotFoundException;
import com.shipyard.workspace.WorkspaceInvitationRevokedException;
import com.shipyard.workspace.WorkspaceInviteeAlreadyMemberException;
import com.shipyard.workspace.WorkspaceMembershipAlreadyExistsException;
import com.shipyard.workspace.WorkspaceMemberNotFoundException;
import com.shipyard.workspace.WorkspaceNotFoundException;
import com.shipyard.workspace.WorkspaceSelfRemovalNotAllowedException;
import com.shipyard.workspace.WorkspaceSelfOwnershipTransferNotAllowedException;
import com.shipyard.workspace.SoleWorkspaceOwnerCannotLeaveException;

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

	@ExceptionHandler(WorkspaceMemberNotFoundException.class)
	public ResponseEntity<ApiError> handleWorkspaceMemberNotFound(WorkspaceMemberNotFoundException exception) {
		return ResponseEntity.status(HttpStatus.NOT_FOUND)
				.body(new ApiError(exception.getMessage()));
	}

	@ExceptionHandler(WorkspaceInvitationNotFoundException.class)
	public ResponseEntity<ApiError> handleWorkspaceInvitationNotFound(
			WorkspaceInvitationNotFoundException exception) {
		return ResponseEntity.status(HttpStatus.NOT_FOUND)
				.body(new ApiError(exception.getMessage()));
	}

	@ExceptionHandler(WorkspaceInvitationAlreadyPendingException.class)
	public ResponseEntity<ApiError> handleWorkspaceInvitationAlreadyPending(
			WorkspaceInvitationAlreadyPendingException exception) {
		return ResponseEntity.status(HttpStatus.CONFLICT)
				.body(new ApiError(exception.getMessage()));
	}

	@ExceptionHandler(WorkspaceInviteeAlreadyMemberException.class)
	public ResponseEntity<ApiError> handleWorkspaceInviteeAlreadyMember(
			WorkspaceInviteeAlreadyMemberException exception) {
		return ResponseEntity.status(HttpStatus.CONFLICT)
				.body(new ApiError(exception.getMessage()));
	}

	@ExceptionHandler(WorkspaceInvitationExpiredException.class)
	public ResponseEntity<ApiError> handleWorkspaceInvitationExpired(
			WorkspaceInvitationExpiredException exception) {
		return ResponseEntity.status(HttpStatus.GONE)
				.body(new ApiError(exception.getMessage()));
	}

	@ExceptionHandler(WorkspaceInvitationRevokedException.class)
	public ResponseEntity<ApiError> handleWorkspaceInvitationRevoked(
			WorkspaceInvitationRevokedException exception) {
		return ResponseEntity.status(HttpStatus.GONE)
				.body(new ApiError(exception.getMessage()));
	}

	@ExceptionHandler(WorkspaceInvitationAlreadyAcceptedException.class)
	public ResponseEntity<ApiError> handleWorkspaceInvitationAlreadyAccepted(
			WorkspaceInvitationAlreadyAcceptedException exception) {
		return ResponseEntity.status(HttpStatus.CONFLICT)
				.body(new ApiError(exception.getMessage()));
	}

	@ExceptionHandler(WorkspaceSelfRemovalNotAllowedException.class)
	public ResponseEntity<ApiError> handleWorkspaceSelfRemovalNotAllowed(
			WorkspaceSelfRemovalNotAllowedException exception) {
		return ResponseEntity.badRequest().body(new ApiError(exception.getMessage()));
	}

	@ExceptionHandler(WorkspaceSelfOwnershipTransferNotAllowedException.class)
	public ResponseEntity<ApiError> handleWorkspaceSelfOwnershipTransferNotAllowed(
			WorkspaceSelfOwnershipTransferNotAllowedException exception) {
		return ResponseEntity.badRequest().body(new ApiError(exception.getMessage()));
	}

	@ExceptionHandler(SoleWorkspaceOwnerCannotLeaveException.class)
	public ResponseEntity<ApiError> handleSoleWorkspaceOwnerCannotLeave(
			SoleWorkspaceOwnerCannotLeaveException exception) {
		return ResponseEntity.status(HttpStatus.CONFLICT)
				.body(new ApiError(exception.getMessage()));
	}

	@ExceptionHandler(UserNotFoundException.class)
	public ResponseEntity<ApiError> handleUserNotFound(UserNotFoundException exception) {
		return ResponseEntity.status(HttpStatus.NOT_FOUND)
				.body(new ApiError(exception.getMessage()));
	}

	@ExceptionHandler(WorkspaceMembershipAlreadyExistsException.class)
	public ResponseEntity<ApiError> handleWorkspaceMembershipAlreadyExists(
			WorkspaceMembershipAlreadyExistsException exception) {
		return ResponseEntity.status(HttpStatus.CONFLICT)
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
