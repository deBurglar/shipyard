package com.shipyard.workspace;

import java.util.List;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import jakarta.validation.Valid;

@RestController
@RequestMapping("/api/workspaces")
public class WorkspaceController {

	private final WorkspaceService workspaceService;
	private final WorkspaceInvitationService invitationService;

	public WorkspaceController(
			WorkspaceService workspaceService,
			WorkspaceInvitationService invitationService) {
		this.workspaceService = workspaceService;
		this.invitationService = invitationService;
	}

	@GetMapping
	public ResponseEntity<List<WorkspaceResponse>> getWorkspaces(Authentication authentication) {
		UUID userId = (UUID) authentication.getPrincipal();
		List<WorkspaceResponse> response = workspaceService.getWorkspacesForUser(userId).stream()
				.map(workspace -> new WorkspaceResponse(
						workspace.getId(),
						workspace.getName(),
						workspace.getCreatedAt()))
				.toList();

		return ResponseEntity.ok(response);
	}

	@GetMapping("/{workspaceId}")
	public ResponseEntity<WorkspaceResponse> getWorkspace(
			@PathVariable UUID workspaceId,
			Authentication authentication) {
		UUID userId = (UUID) authentication.getPrincipal();
		Workspace workspace = workspaceService.getWorkspaceForUser(workspaceId, userId);

		WorkspaceResponse response = new WorkspaceResponse(
				workspace.getId(),
				workspace.getName(),
				workspace.getCreatedAt());

		return ResponseEntity.ok(response);
	}

	@GetMapping("/{workspaceId}/members")
	public ResponseEntity<List<WorkspaceMemberResponse>> getWorkspaceMembers(
			@PathVariable UUID workspaceId,
			Authentication authentication) {
		UUID userId = (UUID) authentication.getPrincipal();
		List<WorkspaceMemberResponse> response = workspaceService
				.getWorkspaceMembers(workspaceId, userId)
				.stream()
				.map(membership -> new WorkspaceMemberResponse(
						membership.getUser().getId(),
						membership.getUser().getDisplayName(),
						membership.getUser().getEmail(),
						membership.getRole(),
						membership.getJoinedAt()))
				.toList();

		return ResponseEntity.ok(response);
	}

	@PostMapping("/{workspaceId}/members")
	public ResponseEntity<WorkspaceMemberResponse> addWorkspaceMember(
			@PathVariable UUID workspaceId,
			@Valid @RequestBody AddWorkspaceMemberRequest request,
			Authentication authentication) {
		UUID requesterUserId = (UUID) authentication.getPrincipal();
		WorkspaceMembership membership = workspaceService.addWorkspaceMember(
				workspaceId,
				requesterUserId,
				request.email());

		WorkspaceMemberResponse response = new WorkspaceMemberResponse(
				membership.getUser().getId(),
				membership.getUser().getDisplayName(),
				membership.getUser().getEmail(),
				membership.getRole(),
				membership.getJoinedAt());

		return ResponseEntity.status(HttpStatus.CREATED).body(response);
	}

	@PostMapping("/{workspaceId}/invitations")
	public ResponseEntity<CreateWorkspaceInvitationResponse> createWorkspaceInvitation(
			@PathVariable UUID workspaceId,
			@Valid @RequestBody CreateWorkspaceInvitationRequest request,
			Authentication authentication) {
		UUID requesterUserId = (UUID) authentication.getPrincipal();
		CreateWorkspaceInvitationResponse response = invitationService.createInvitation(
				workspaceId,
				requesterUserId,
				request.email());

		return ResponseEntity.status(HttpStatus.CREATED).body(response);
	}

	@DeleteMapping("/{workspaceId}/invitations/{invitationId}")
	public ResponseEntity<Void> revokeWorkspaceInvitation(
			@PathVariable UUID workspaceId,
			@PathVariable UUID invitationId,
			Authentication authentication) {
		UUID requesterUserId = (UUID) authentication.getPrincipal();
		invitationService.revokeInvitation(workspaceId, requesterUserId, invitationId);

		return ResponseEntity.noContent().build();
	}

	@DeleteMapping("/{workspaceId}/members/{userId}")
	public ResponseEntity<Void> removeWorkspaceMember(
			@PathVariable UUID workspaceId,
			@PathVariable UUID userId,
			Authentication authentication) {
		UUID requesterUserId = (UUID) authentication.getPrincipal();
		workspaceService.removeWorkspaceMember(workspaceId, requesterUserId, userId);

		return ResponseEntity.noContent().build();
	}

	@DeleteMapping("/{workspaceId}/members/me")
	public ResponseEntity<Void> leaveWorkspace(
			@PathVariable UUID workspaceId,
			Authentication authentication) {
		UUID userId = (UUID) authentication.getPrincipal();
		workspaceService.leaveWorkspace(workspaceId, userId);

		return ResponseEntity.noContent().build();
	}

	@PutMapping("/{workspaceId}/owner")
	public ResponseEntity<Void> transferWorkspaceOwnership(
			@PathVariable UUID workspaceId,
			@Valid @RequestBody TransferWorkspaceOwnershipRequest request,
			Authentication authentication) {
		UUID requesterUserId = (UUID) authentication.getPrincipal();
		workspaceService.transferWorkspaceOwnership(
				workspaceId,
				requesterUserId,
				request.targetUserId());

		return ResponseEntity.noContent().build();
	}

	@PostMapping
	public ResponseEntity<WorkspaceResponse> createWorkspace(
			@Valid @RequestBody CreateWorkspaceRequest request,
			Authentication authentication) {
		UUID userId = (UUID) authentication.getPrincipal();
		Workspace workspace = workspaceService.createWorkspace(request.name(), userId);

		WorkspaceResponse response = new WorkspaceResponse(
				workspace.getId(),
				workspace.getName(),
				workspace.getCreatedAt());

		return ResponseEntity.status(HttpStatus.CREATED).body(response);
	}
}
