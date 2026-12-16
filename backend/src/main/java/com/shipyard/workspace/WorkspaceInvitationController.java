package com.shipyard.workspace;

import java.util.UUID;

import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import jakarta.validation.Valid;

@RestController
@RequestMapping("/api/invitations")
public class WorkspaceInvitationController {

	private final WorkspaceInvitationService invitationService;

	public WorkspaceInvitationController(WorkspaceInvitationService invitationService) {
		this.invitationService = invitationService;
	}

	@PostMapping("/accept")
	public ResponseEntity<Void> acceptWorkspaceInvitation(
			@Valid @RequestBody AcceptWorkspaceInvitationRequest request,
			Authentication authentication) {
		UUID authenticatedUserId = (UUID) authentication.getPrincipal();
		invitationService.acceptInvitation(request.token(), authenticatedUserId);

		return ResponseEntity.noContent().build();
	}
}
