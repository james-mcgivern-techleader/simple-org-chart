package com.jm.simpleorgchart.user;

import jakarta.validation.Valid;

import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.jm.simpleorgchart.auth.LocalOidcUser;
import com.jm.simpleorgchart.personprofile.ProfileEtag;

import io.swagger.v3.oas.annotations.Operation;

@RestController
@RequestMapping(value = "/api/profile", produces = MediaType.APPLICATION_JSON_VALUE)
@PreAuthorize("@localUserAuthorization.isKnown(authentication)")
public class UserProfileController {

	private final UserProfileService service;
	private final com.jm.simpleorgchart.history.OrganisationChangeContextFactory contexts;

	public UserProfileController(UserProfileService service,com.jm.simpleorgchart.history.OrganisationChangeContextFactory contexts) {
		this.contexts=contexts;
		this.service = service;
	}

	@GetMapping
	@Operation(operationId = "getProfile")
	public ResponseEntity<UserProfileResponse> get(Authentication authentication) {
		return response(service.get(localUserId(authentication)));
	}

	@PutMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
	@Operation(operationId = "replaceProfile")
	public ResponseEntity<UserProfileResponse> update(Authentication authentication, @Valid @RequestBody UserProfileRequest request,
			@RequestHeader(value="If-Match", required=false) String ifMatch) {
		ProfileEtag.require(ifMatch);
		return response(service.update(contexts.selfService((LocalOidcUser)authentication.getPrincipal(),null),localUserId(authentication), request, ifMatch));
	}

	private static ResponseEntity<UserProfileResponse> response(UserProfileResponse response) {
		return ResponseEntity.ok().eTag(ProfileEtag.of(response)).body(response);
	}

	private static java.util.UUID localUserId(Authentication authentication) {
		return ((LocalOidcUser) authentication.getPrincipal()).localUserId();
	}
}
