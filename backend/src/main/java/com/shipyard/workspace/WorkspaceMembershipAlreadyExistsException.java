package com.shipyard.workspace;

public class WorkspaceMembershipAlreadyExistsException extends RuntimeException {

	public WorkspaceMembershipAlreadyExistsException() {
		super("User is already a member of this workspace.");
	}

	public WorkspaceMembershipAlreadyExistsException(Throwable cause) {
		super("User is already a member of this workspace.", cause);
	}
}
