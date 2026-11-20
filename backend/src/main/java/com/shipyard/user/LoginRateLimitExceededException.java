package com.shipyard.user;

public class LoginRateLimitExceededException extends RuntimeException {

	public LoginRateLimitExceededException() {
		super("Too many login attempts. Please try again later.");
	}
}
