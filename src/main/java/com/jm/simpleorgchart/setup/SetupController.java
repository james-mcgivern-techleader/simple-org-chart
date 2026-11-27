package com.jm.simpleorgchart.setup;

import java.util.UUID;

import jakarta.validation.Valid;

import org.springframework.http.MediaType;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.jm.simpleorgchart.auth.LocalOidcUser;
import com.jm.simpleorgchart.jobrole.JobRoleRequest;
import com.jm.simpleorgchart.team.TeamRequest;
import com.jm.simpleorgchart.user.UserProfileRequest;

import io.swagger.v3.oas.annotations.Operation;

@RestController
@RequestMapping(value = "/api/setup", produces = MediaType.APPLICATION_JSON_VALUE)
@PreAuthorize("@localUserAuthorization.isKnown(authentication)")
public class SetupController {

	private final SetupWorkflowService service;

	public SetupController(SetupWorkflowService service) {
		this.service = service;
	}

	@PostMapping(value = "/job-role", consumes = MediaType.APPLICATION_JSON_VALUE)
	@Operation(operationId = "createSetupJobRole")
	public SetupResponse createJobRole(Authentication authentication, @Valid @RequestBody JobRoleRequest request) {
		return SetupResponse.from(service.createJobRole(localUserId(authentication), request));
	}

	@PostMapping(value = "/team", consumes = MediaType.APPLICATION_JSON_VALUE)
	@Operation(operationId = "createSetupTeam")
	public SetupResponse createTeam(Authentication authentication, @Valid @RequestBody TeamRequest request) {
		return SetupResponse.from(service.createTeam(localUserId(authentication), request));
	}

	@PostMapping("/team/skip")
	@Operation(operationId = "skipSetupTeam")
	public SetupResponse skipTeam(Authentication authentication) {
		return SetupResponse.from(service.skipTeam(localUserId(authentication)));
	}

	@PutMapping(value = "/profile", consumes = MediaType.APPLICATION_JSON_VALUE)
	@Operation(operationId = "completeSetupProfile")
	public SetupResponse completeProfile(
			Authentication authentication,
			@Valid @RequestBody UserProfileRequest request) {
		return SetupResponse.from(service.completeProfile(localUserId(authentication), request.toCommand()));
	}

	private static UUID localUserId(Authentication authentication) {
		return ((LocalOidcUser) authentication.getPrincipal()).localUserId();
	}
}
