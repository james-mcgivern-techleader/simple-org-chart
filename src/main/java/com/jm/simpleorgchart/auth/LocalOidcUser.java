package com.jm.simpleorgchart.auth;

import java.io.Serial;
import java.io.Serializable;
import java.util.Collection;
import java.util.Map;
import java.util.UUID;

import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.oauth2.core.oidc.OidcIdToken;
import org.springframework.security.oauth2.core.oidc.OidcUserInfo;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;

public final class LocalOidcUser implements OidcUser, Serializable {

	@Serial
	private static final long serialVersionUID = 1L;

	private final UUID localUserId;
	private final OidcUser delegate;

	public LocalOidcUser(UUID localUserId, OidcUser delegate) {
		this.localUserId = localUserId;
		this.delegate = delegate;
	}

	public UUID localUserId() {
		return localUserId;
	}

	@Override
	public Map<String, Object> getClaims() {
		return delegate.getClaims();
	}

	@Override
	public OidcUserInfo getUserInfo() {
		return delegate.getUserInfo();
	}

	@Override
	public OidcIdToken getIdToken() {
		return delegate.getIdToken();
	}

	@Override
	public Collection<? extends GrantedAuthority> getAuthorities() {
		return delegate.getAuthorities();
	}

	@Override
	public Map<String, Object> getAttributes() {
		return delegate.getAttributes();
	}

	@Override
	public String getName() {
		return delegate.getName();
	}

	@Override
	public String toString() {
		return "LocalOidcUser[localUserId=" + localUserId + "]";
	}
}
