package com.jm.simpleorgchart.health;

import org.springframework.http.MediaType;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.jm.simpleorgchart.auth.LocalUserAuthorization;
import com.jm.simpleorgchart.user.UserRole;

import io.swagger.v3.oas.annotations.Operation;

@RestController
@RequestMapping(value = "/api/organisation-health", produces = MediaType.APPLICATION_JSON_VALUE)
public class OrganisationHealthController {

	private final OrganisationHealthService service;
	private final LocalUserAuthorization localUserAuthorization;

	public OrganisationHealthController(
			OrganisationHealthService service,
			LocalUserAuthorization localUserAuthorization) {
		this.service = service;
		this.localUserAuthorization = localUserAuthorization;
	}

	@GetMapping
	@PreAuthorize("@localUserAuthorization.hasRole(authentication, T(com.jm.simpleorgchart.user.UserRole).USER)")
	@Operation(operationId = "getOrganisationHealth")
	public OrganisationHealthResponse get(Authentication authentication) {
		boolean includeAttention = localUserAuthorization.hasRole(authentication, UserRole.ADMIN);
		return OrganisationHealthResponse.from(service.calculate(includeAttention));
	}
}
