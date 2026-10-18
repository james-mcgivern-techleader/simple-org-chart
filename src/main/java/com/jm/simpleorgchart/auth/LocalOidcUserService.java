package com.jm.simpleorgchart.auth;

import org.springframework.dao.DataAccessException;
import org.springframework.transaction.TransactionException;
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
		catch (InvalidOidcIdentityException exception) {
			throw authenticationFailure("local_claim_validation_failed", exception);
		}
		catch (IdentityLinkConflictException exception) {
			throw authenticationFailure("local_identity_linking_failed", exception);
		}
		catch (DataAccessException | TransactionException exception) {
			throw authenticationFailure("local_persistence_failed", exception);
		}
		catch (RuntimeException exception) {
			throw authenticationFailure("local_user_provisioning_failed", exception);
		}
	}

	private static OAuth2AuthenticationException authenticationFailure(String code, RuntimeException cause) {
		return new OAuth2AuthenticationException(new OAuth2Error(code), "Unable to complete OIDC login", cause);
	}
}
