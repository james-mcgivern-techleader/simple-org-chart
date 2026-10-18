package com.jm.simpleorgchart.auth;

import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Component;

import com.jm.simpleorgchart.user.UserRepository;
import com.jm.simpleorgchart.user.UserRole;

@Component("localUserAuthorization")
public class LocalUserAuthorization {

	private final UserRepository userRepository;

	public LocalUserAuthorization(UserRepository userRepository) {
		this.userRepository = userRepository;
	}

	public boolean hasRole(Authentication authentication, UserRole role) {
		if (!isLocalAuthentication(authentication)) {
			return false;
		}
		LocalOidcUser principal = (LocalOidcUser) authentication.getPrincipal();
		return userRepository.findById(principal.localUserId())
				.map(user -> user.hasRole(role))
				.orElse(false);
	}

	public boolean isKnown(Authentication authentication) {
		if (!isLocalAuthentication(authentication)) {
			return false;
		}
		LocalOidcUser principal = (LocalOidcUser) authentication.getPrincipal();
		return userRepository.existsById(principal.localUserId());
	}

	private static boolean isLocalAuthentication(Authentication authentication) {
		return authentication != null && authentication.isAuthenticated()
				&& authentication.getPrincipal() instanceof LocalOidcUser;
	}
}
