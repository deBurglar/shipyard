package com.shipyard.workspace;

import java.time.Instant;
import java.util.UUID;

public record CreateWorkspaceInvitationResponse(
		UUID invitationId,
		String invitedEmail,
		Instant expiresAt,
		String token) {
}
