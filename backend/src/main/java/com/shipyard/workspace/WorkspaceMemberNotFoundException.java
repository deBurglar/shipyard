package com.shipyard.workspace;

public class WorkspaceMemberNotFoundException extends RuntimeException {

	public WorkspaceMemberNotFoundException() {
		super("Workspace member not found.");
	}
}
