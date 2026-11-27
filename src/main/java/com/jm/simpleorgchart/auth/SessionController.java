package com.jm.simpleorgchart.auth;

import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import com.jm.simpleorgchart.user.UserRepository;
import com.jm.simpleorgchart.setup.ApplicationSetupService;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;

@RestController
public class SessionController {

	private final UserRepository userRepository;
	private final ApplicationSetupService setupService;

	public SessionController(UserRepository userRepository, ApplicationSetupService setupService) {
		this.userRepository = userRepository;
		this.setupService = setupService;
	}

	@GetMapping("/api/session")
	@Operation(operationId = "getSession")
	@ApiResponse(responseCode = "200", description = "Successful response",
			content = @Content(mediaType = "application/json", schema = @Schema(implementation = SessionResponse.class)))
	public SessionResponse session(Authentication authentication) {
		if (authentication == null || !authentication.isAuthenticated()
				|| !(authentication.getPrincipal() instanceof LocalOidcUser principal)) {
			return SessionResponse.anonymous();
		}
		return userRepository.findById(principal.localUserId())
				.map(user -> SessionResponse.authenticated(user, setupService.statusFor(user.getId())))
				.orElseGet(SessionResponse::anonymous);
	}
}
