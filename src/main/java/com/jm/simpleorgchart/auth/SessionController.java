package com.jm.simpleorgchart.auth;

import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import com.jm.simpleorgchart.user.UserRepository;

@RestController
public class SessionController {

	private final UserRepository userRepository;

	public SessionController(UserRepository userRepository) {
		this.userRepository = userRepository;
	}

	@GetMapping("/api/session")
	public SessionResponse session(Authentication authentication) {
		if (authentication == null || !authentication.isAuthenticated()
				|| !(authentication.getPrincipal() instanceof LocalOidcUser principal)) {
			return SessionResponse.anonymous();
		}
		return userRepository.findById(principal.localUserId())
				.map(SessionResponse::authenticated)
				.orElseGet(SessionResponse::anonymous);
	}
}
