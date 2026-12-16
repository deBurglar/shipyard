package com.shipyard.workspace;

public class WorkspaceInvitationRevokedException extends RuntimeException {

	public WorkspaceInvitationRevokedException() {
		super("Workspace invitation has been revoked.");
	}
}
