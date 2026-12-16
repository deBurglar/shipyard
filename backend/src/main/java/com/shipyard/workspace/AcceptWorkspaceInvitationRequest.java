package com.shipyard.workspace;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record AcceptWorkspaceInvitationRequest(
		@NotBlank @Size(max = 256) String token) {
}
