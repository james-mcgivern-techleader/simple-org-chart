package com.jm.simpleorgchart.auth;

public class IdentityLinkConflictException extends RuntimeException {

	public IdentityLinkConflictException(String reason) {
		super("OIDC identity link conflicts with an existing local user: " + reason);
	}
}
