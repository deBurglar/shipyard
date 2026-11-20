package com.shipyard.user;

public class AuthenticatedUserNotFoundException extends RuntimeException {

	public AuthenticatedUserNotFoundException() {
		super("Authentication is no longer valid.");
	}
}
