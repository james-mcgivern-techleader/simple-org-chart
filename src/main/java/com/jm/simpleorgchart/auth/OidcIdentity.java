package com.jm.simpleorgchart.auth;

public record OidcIdentity(
		String issuer,
		String subject,
		String email,
		Boolean emailVerified,
		String name,
		String givenName,
		String familyName) {
}
