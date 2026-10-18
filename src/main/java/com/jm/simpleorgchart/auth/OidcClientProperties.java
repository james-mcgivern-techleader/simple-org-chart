package com.jm.simpleorgchart.auth;

import java.net.URI;
import java.util.List;
import java.util.Map;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.web.util.UriComponentsBuilder;

@ConfigurationProperties("app.security.oidc")
public record OidcClientProperties(
		URI issuer,
		URI authorizationUri,
		URI tokenUri,
		URI userInfoUri,
		URI jwkSetUri,
		URI endSessionUri,
		String clientId,
		String clientSecret,
		List<String> scopes,
		String redirectUri) {

	public OidcClientProperties {
		requireHttpUri(issuer, "issuer");
		requireHttpUri(authorizationUri, "authorization-uri");
		requireHttpUri(tokenUri, "token-uri");
		requireHttpUri(userInfoUri, "user-info-uri");
		requireHttpUri(jwkSetUri, "jwk-set-uri");
		requireHttpUri(endSessionUri, "end-session-uri");
		requireText(clientId, "client-id");
		requireText(clientSecret, "client-secret");
		if (scopes == null || !scopes.contains("openid")) {
			throw new IllegalArgumentException("app.security.oidc.scopes must contain openid");
		}
		scopes = List.copyOf(scopes);
		if (redirectUri == null || !redirectUri.contains("{registrationId}")) {
			throw new IllegalArgumentException("app.security.oidc.redirect-uri must contain {registrationId}");
		}
		try {
			String expanded = UriComponentsBuilder.fromUriString(redirectUri).build().expand(Map.of(
					"baseUrl", "https://example.test:8443/app", "baseScheme", "https",
					"baseHost", "example.test", "basePort", ":8443", "basePath", "/app",
					"registrationId", SecurityConfiguration.REGISTRATION_ID, "action", "login")).toUriString();
			requireHttpUri(URI.create(expanded), "redirect-uri");
		}
		catch (IllegalArgumentException exception) {
			throw new IllegalArgumentException("app.security.oidc.redirect-uri must expand to an absolute HTTP(S) URI with a host");
		}
	}

	private static void requireHttpUri(URI uri, String property) {
		if (uri == null || !uri.isAbsolute() || uri.isOpaque() || uri.getHost() == null || uri.getHost().isBlank()
				|| !("http".equalsIgnoreCase(uri.getScheme()) || "https".equalsIgnoreCase(uri.getScheme()))) {
			throw new IllegalArgumentException("app.security.oidc." + property + " must be an absolute HTTP(S) URI");
		}
	}

	private static void requireText(String value, String property) {
		if (value == null || value.isBlank()) {
			throw new IllegalArgumentException("app.security.oidc." + property + " must not be blank");
		}
	}
}
