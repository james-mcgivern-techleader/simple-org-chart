package com.jm.simpleorgchart.auth;

import java.io.IOException;
import java.util.UUID;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.web.authentication.AuthenticationFailureHandler;

final class OidcAuthenticationFailureHandler implements AuthenticationFailureHandler {

	private static final Logger LOGGER = LoggerFactory.getLogger(OidcAuthenticationFailureHandler.class);

	@Override
	public void onAuthenticationFailure(
			HttpServletRequest request, HttpServletResponse response, AuthenticationException exception) throws IOException {
		String category = exception instanceof OAuth2AuthenticationException oauth2 ? switch (oauth2.getError().getErrorCode()) {
			case "local_claim_validation_failed" -> "claim-validation";
			case "local_identity_linking_failed" -> "linking";
			case "local_user_provisioning_failed" -> "provisioning";
			case "local_persistence_failed" -> "persistence";
			default -> "protocol";
		} : "protocol";
		// Never log the exception or its cause: provider and database messages can contain secrets or claims.
		String correlationId = UUID.randomUUID().toString();
		LOGGER.atWarn().addKeyValue("category", category)
				.addKeyValue("correlationId", correlationId)
				.log("OIDC authentication failed category={} correlationId={}", category, correlationId);
		response.sendRedirect(request.getContextPath() + "/?loginError");
	}
}
