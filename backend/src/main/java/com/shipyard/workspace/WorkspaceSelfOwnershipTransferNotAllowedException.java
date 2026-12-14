package com.shipyard.workspace;

public class WorkspaceSelfOwnershipTransferNotAllowedException extends RuntimeException {

	public WorkspaceSelfOwnershipTransferNotAllowedException() {
		super("You cannot transfer ownership to yourself.");
	}
}
