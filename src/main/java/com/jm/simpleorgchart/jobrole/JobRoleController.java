package com.jm.simpleorgchart.jobrole;

import java.net.URI;
import java.util.List;
import java.util.UUID;
import org.springframework.security.core.Authentication;
import com.jm.simpleorgchart.auth.LocalOidcUser;
import com.jm.simpleorgchart.history.OrganisationChangeContextFactory;

import jakarta.validation.Valid;

import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.responses.ApiResponse;

@RestController
@RequestMapping(value = "/api/job-roles", produces = MediaType.APPLICATION_JSON_VALUE)
public class JobRoleController {

	private final JobRoleService service;
	private final OrganisationChangeContextFactory contexts;

	public JobRoleController(JobRoleService service, OrganisationChangeContextFactory contexts) {
		this.service = service;
		this.contexts = contexts;
	}

	@PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
	@PreAuthorize("@localUserAuthorization.hasRole(authentication, T(com.jm.simpleorgchart.user.UserRole).ADMIN)")
	@Operation(operationId = "createJobRole")
	@ApiResponse(responseCode = "201", description = "Created", useReturnTypeSchema = true)
	public ResponseEntity<JobRoleResponse> create(Authentication authentication, @Valid @RequestBody JobRoleRequest request) {
		JobRoleResponse response = JobRoleResponse.from(service.create(contexts.administrator((LocalOidcUser) authentication.getPrincipal(), null), request.name()));
		return ResponseEntity.created(URI.create("/api/job-roles/" + response.id())).body(response);
	}

	@GetMapping("/{id}")
	@PreAuthorize("@localUserAuthorization.hasRole(authentication, T(com.jm.simpleorgchart.user.UserRole).USER)")
	@Operation(operationId = "getJobRole")
	public JobRoleResponse get(@PathVariable UUID id) {
		return JobRoleResponse.from(service.get(id));
	}

	@GetMapping
	@PreAuthorize("@localUserAuthorization.hasRole(authentication, T(com.jm.simpleorgchart.user.UserRole).USER)")
	@Operation(operationId = "listJobRoles")
	public List<JobRoleResponse> list() {
		return service.list().stream().map(JobRoleResponse::from).toList();
	}

	@PutMapping(value = "/{id}", consumes = MediaType.APPLICATION_JSON_VALUE)
	@PreAuthorize("@localUserAuthorization.hasRole(authentication, T(com.jm.simpleorgchart.user.UserRole).ADMIN)")
	@Operation(operationId = "replaceJobRole")
	public JobRoleResponse replace(Authentication authentication, @PathVariable UUID id, @Valid @RequestBody JobRoleRequest request) {
		return JobRoleResponse.from(service.replace(contexts.administrator((LocalOidcUser) authentication.getPrincipal(), null), id, request.name()));
	}

	@DeleteMapping("/{id}")
	@PreAuthorize("@localUserAuthorization.hasRole(authentication, T(com.jm.simpleorgchart.user.UserRole).ADMIN)")
	@Operation(operationId = "deleteJobRole")
	@ApiResponse(responseCode = "204", description = "Deleted", content = @Content)
	public ResponseEntity<Void> delete(Authentication authentication, @PathVariable UUID id) {
		service.delete(contexts.administrator((LocalOidcUser) authentication.getPrincipal(), null), id);
		return ResponseEntity.noContent().build();
	}
}
