package com.jm.simpleorgchart.user;

import jakarta.validation.Valid;

import org.springframework.http.MediaType;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.jm.simpleorgchart.auth.LocalOidcUser;

import io.swagger.v3.oas.annotations.Operation;

@RestController
@RequestMapping(value = "/api/profile", produces = MediaType.APPLICATION_JSON_VALUE)
@PreAuthorize("@localUserAuthorization.isKnown(authentication)")
public class UserProfileController {

	private final UserProfileService service;

	public UserProfileController(UserProfileService service) {
		this.service = service;
	}

	@GetMapping
	@Operation(operationId = "getProfile")
	public UserProfileResponse get(Authentication authentication) {
		return service.get(localUserId(authentication));
	}

	@PutMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
	@Operation(operationId = "replaceProfile")
	public UserProfileResponse update(Authentication authentication, @Valid @RequestBody UserProfileRequest request) {
		return service.update(localUserId(authentication), request.toCommand());
	}

	private static java.util.UUID localUserId(Authentication authentication) {
		return ((LocalOidcUser) authentication.getPrincipal()).localUserId();
	}
}
