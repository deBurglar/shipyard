package com.shipyard.workspace;

public class WorkspaceInviteeAlreadyMemberException extends RuntimeException {

	public WorkspaceInviteeAlreadyMemberException() {
		super("User is already a member of this workspace.");
	}
}
