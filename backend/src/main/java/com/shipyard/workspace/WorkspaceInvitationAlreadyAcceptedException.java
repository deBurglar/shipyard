package com.shipyard.workspace;

public class WorkspaceInvitationAlreadyAcceptedException extends RuntimeException {

	public WorkspaceInvitationAlreadyAcceptedException() {
		super("Workspace invitation has already been accepted.");
	}
}
