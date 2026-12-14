package com.shipyard.workspace;

import java.time.Instant;
import java.util.UUID;

public record WorkspaceMemberResponse(
		UUID userId,
		String displayName,
		String email,
		WorkspaceRole role,
		Instant joinedAt) {
}
