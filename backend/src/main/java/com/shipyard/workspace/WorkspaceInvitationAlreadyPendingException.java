package com.shipyard.workspace;

public class WorkspaceInvitationAlreadyPendingException extends RuntimeException {

	public WorkspaceInvitationAlreadyPendingException() {
		super("A pending invitation already exists for this user in this workspace.");
	}
}
