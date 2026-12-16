package com.shipyard.user;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;
import org.springframework.http.ResponseEntity;

import com.shipyard.workspace.WorkspaceInvitationAlreadyAcceptedException;
import com.shipyard.workspace.WorkspaceInvitationAlreadyPendingException;
import com.shipyard.workspace.WorkspaceInvitationExpiredException;
import com.shipyard.workspace.WorkspaceInvitationNotFoundException;
import com.shipyard.workspace.WorkspaceInvitationRevokedException;
import com.shipyard.workspace.WorkspaceInviteeAlreadyMemberException;

class GlobalExceptionHandlerTests {

	private final GlobalExceptionHandler exceptionHandler = new GlobalExceptionHandler();

	@Test
	void invitationNotFoundMapsToNotFound() {
		assertError(exceptionHandler.handleWorkspaceInvitationNotFound(
				new WorkspaceInvitationNotFoundException()), 404, "Workspace invitation not found.");
	}

	@Test
	void duplicatePendingInvitationMapsToConflict() {
		assertError(exceptionHandler.handleWorkspaceInvitationAlreadyPending(
				new WorkspaceInvitationAlreadyPendingException()),
				409,
				"A pending invitation already exists for this user in this workspace.");
	}

	@Test
	void inviteeAlreadyMemberMapsToConflict() {
		assertError(exceptionHandler.handleWorkspaceInviteeAlreadyMember(
				new WorkspaceInviteeAlreadyMemberException()),
				409,
				"User is already a member of this workspace.");
	}

	@Test
	void expiredInvitationMapsToGone() {
		assertError(exceptionHandler.handleWorkspaceInvitationExpired(
				new WorkspaceInvitationExpiredException()), 410, "Workspace invitation has expired.");
	}

	@Test
	void revokedInvitationMapsToGone() {
		assertError(exceptionHandler.handleWorkspaceInvitationRevoked(
				new WorkspaceInvitationRevokedException()), 410, "Workspace invitation has been revoked.");
	}

	@Test
	void alreadyAcceptedInvitationMapsToConflict() {
		assertError(exceptionHandler.handleWorkspaceInvitationAlreadyAccepted(
				new WorkspaceInvitationAlreadyAcceptedException()),
				409,
				"Workspace invitation has already been accepted.");
	}

	private void assertError(ResponseEntity<GlobalExceptionHandler.ApiError> response, int status, String message) {
		assertEquals(status, response.getStatusCode().value());
		assertEquals(message, response.getBody().message());
	}
}
