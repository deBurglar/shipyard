package com.shipyard.workspace;

public class WorkspaceSelfRemovalNotAllowedException extends RuntimeException {

	public WorkspaceSelfRemovalNotAllowedException() {
		super("You cannot remove yourself from this workspace.");
	}
}
