package com.jm.simpleorgchart.auth;

public class InvalidOidcIdentityException extends RuntimeException {

	public InvalidOidcIdentityException(String reason) {
		super("OIDC identity is invalid: " + reason);
	}
}
