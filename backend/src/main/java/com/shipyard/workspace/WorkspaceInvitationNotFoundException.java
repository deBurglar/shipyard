package com.shipyard.workspace;

public class WorkspaceInvitationNotFoundException extends RuntimeException {

	public WorkspaceInvitationNotFoundException() {
		super("Workspace invitation not found.");
	}
}
