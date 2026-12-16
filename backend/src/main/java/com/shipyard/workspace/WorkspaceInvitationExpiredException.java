package com.shipyard.workspace;

public class WorkspaceInvitationExpiredException extends RuntimeException {

	public WorkspaceInvitationExpiredException() {
		super("Workspace invitation has expired.");
	}
}
