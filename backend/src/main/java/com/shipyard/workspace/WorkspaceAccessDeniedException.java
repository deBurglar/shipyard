package com.shipyard.workspace;

public class WorkspaceAccessDeniedException extends RuntimeException {

	public WorkspaceAccessDeniedException() {
		super("You are not a member of this workspace.");
	}

	public WorkspaceAccessDeniedException(String message) {
		super(message);
	}
}
