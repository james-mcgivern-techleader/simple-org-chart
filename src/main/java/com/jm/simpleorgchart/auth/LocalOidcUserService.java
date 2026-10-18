package com.jm.simpleorgchart.auth;

import org.springframework.security.oauth2.client.oidc.userinfo.OidcUserRequest;
import org.springframework.security.oauth2.client.oidc.userinfo.OidcUserService;
import org.springframework.security.oauth2.client.userinfo.OAuth2UserService;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;

import com.jm.simpleorgchart.user.User;

public class LocalOidcUserService implements OAuth2UserService<OidcUserRequest, OidcUser> {

	private final OidcUserService delegate;
	private final AuthenticatedUserService authenticatedUserService;

	public LocalOidcUserService(OidcUserService delegate, AuthenticatedUserService authenticatedUserService) {
		this.delegate = delegate;
		this.authenticatedUserService = authenticatedUserService;
	}

	@Override
	public LocalOidcUser loadUser(OidcUserRequest userRequest) {
		OidcUser oidcUser = delegate.loadUser(userRequest);
		try {
			User user = authenticatedUserService.provision(new OidcIdentity(
					oidcUser.getIssuer().toString(),
					oidcUser.getSubject(),
					oidcUser.getEmail(),
					oidcUser.getEmailVerified(),
					oidcUser.getFullName(),
					oidcUser.getGivenName(),
					oidcUser.getFamilyName()));
			return new LocalOidcUser(user.getId(), oidcUser);
		}
		catch (InvalidOidcIdentityException | IdentityLinkConflictException exception) {
			throw new OAuth2AuthenticationException(
					new OAuth2Error("local_user_provisioning_failed"),
					"Unable to complete OIDC login",
					exception);
		}
	}
}
