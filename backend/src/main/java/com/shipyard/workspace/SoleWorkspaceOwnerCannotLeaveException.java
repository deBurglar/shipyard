package com.shipyard.workspace;

public class SoleWorkspaceOwnerCannotLeaveException extends RuntimeException {

	public SoleWorkspaceOwnerCannotLeaveException() {
		super("The sole owner cannot leave this workspace.");
	}
}
