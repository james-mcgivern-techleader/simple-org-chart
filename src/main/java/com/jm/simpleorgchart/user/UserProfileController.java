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

@RestController
@RequestMapping(value = "/api/profile", produces = MediaType.APPLICATION_JSON_VALUE)
@PreAuthorize("@localUserAuthorization.isKnown(authentication)")
public class UserProfileController {

	private final UserProfileService service;

	public UserProfileController(UserProfileService service) {
		this.service = service;
	}

	@GetMapping
	public UserResponse get(Authentication authentication) {
		return UserResponse.from(service.get(localUserId(authentication)));
	}

	@PutMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
	public UserResponse update(Authentication authentication, @Valid @RequestBody UserProfileRequest request) {
		return UserResponse.from(service.update(localUserId(authentication), request.toCommand()));
	}

	private static java.util.UUID localUserId(Authentication authentication) {
		return ((LocalOidcUser) authentication.getPrincipal()).localUserId();
	}
}
