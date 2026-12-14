package com.shipyard.workspace;

import java.util.UUID;

import jakarta.validation.constraints.NotNull;

public record TransferWorkspaceOwnershipRequest(@NotNull UUID targetUserId) {
}
