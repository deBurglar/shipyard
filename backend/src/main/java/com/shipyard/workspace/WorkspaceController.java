package com.shipyard.workspace;

import java.util.List;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import jakarta.validation.Valid;

@RestController
@RequestMapping("/api/workspaces")
public class WorkspaceController {

	private final WorkspaceService workspaceService;

	public WorkspaceController(WorkspaceService workspaceService) {
		this.workspaceService = workspaceService;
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
