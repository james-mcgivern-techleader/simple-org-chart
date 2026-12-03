package com.jm.simpleorgchart.user;

import java.net.URI;
import java.util.List;
import java.util.UUID;

import jakarta.validation.Valid;

import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.jm.simpleorgchart.auth.LocalOidcUser;
import com.jm.simpleorgchart.history.OrganisationChangeContextFactory;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;

@RestController
@RequestMapping(value = "/api/users", produces = MediaType.APPLICATION_JSON_VALUE)
@PreAuthorize("@localUserAuthorization.hasRole(authentication, T(com.jm.simpleorgchart.user.UserRole).ADMIN)")
public class UserController {

	private final UserService service;
	private final OrganisationChangeContextFactory contexts;

	public UserController(UserService service, OrganisationChangeContextFactory contexts) {
		this.service = service;
		this.contexts = contexts;
	}

	@PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
	@PreAuthorize("@localUserAuthorization.hasRole(authentication, T(com.jm.simpleorgchart.user.UserRole).ADMIN)")
	@Operation(operationId = "createUser")
	@ApiResponse(responseCode = "201", description = "Created", useReturnTypeSchema = true)
	public ResponseEntity<UserResponse> create(Authentication authentication, @Valid @RequestBody UserRequest request) {
		UserResponse response = UserResponse.from(service.create(contexts.administrator((LocalOidcUser) authentication.getPrincipal(), null), request.toCommand()));
		return ResponseEntity.created(URI.create("/api/users/" + response.id())).body(response);
	}

	@GetMapping("/{id}")
	@Operation(operationId = "getUser")
	public UserResponse get(@PathVariable UUID id) {
		return UserResponse.from(service.get(id));
	}

	@GetMapping("/search")
	@PreAuthorize("@localUserAuthorization.hasRole(authentication, T(com.jm.simpleorgchart.user.UserRole).ADMIN)")
	@Operation(operationId = "searchUsers")
	public List<UserSearchResponse> search(@RequestParam String query) {
		return service.search(UserSearchQuery.of(query)).stream().map(UserSearchResponse::from).toList();
	}

	@GetMapping
	@Operation(operationId = "listUsers")
	public UserListResponse list(
			@Parameter(schema = @Schema(type = "integer", format = "int32", minimum = "0", defaultValue = "0"))
			@RequestParam(defaultValue = "0") int page,
			@Parameter(schema = @Schema(type = "integer", format = "int32", allowableValues = {"25", "50", "100"}, defaultValue = "25"))
			@RequestParam(defaultValue = "25") int size,
			@Parameter(schema = @Schema(allowableValues = {"fullName", "email", "team", "jobRole", "supplierName"},
					defaultValue = "fullName"))
			@RequestParam(defaultValue = "fullName") String sort,
			@Parameter(schema = @Schema(allowableValues = {"asc", "desc"}, defaultValue = "asc"))
			@RequestParam(defaultValue = "asc") String direction,
			@Parameter(schema = @Schema(allowableValues = {"fullName", "email", "team", "jobRole", "supplierName"}))
			@RequestParam(required = false) String searchField,
			@RequestParam(required = false) String query,
			@Parameter(schema = @Schema(allowableValues = {"without-team", "incomplete-profile"}))
			@RequestParam(required = false) String healthFilter) {
		if (query != null && !query.isBlank() && searchField == null) {
			if (healthFilter != null) throw new IllegalArgumentException("Search does not support a health filter");
			return UserListResponse.from(service.searchPage(query, page, size));
		}
		return UserListResponse.from(service.list(UserListQuery.of(
				page, size, sort, direction, searchField, query, healthFilter)));
	}

	@PutMapping(value = "/{id}", consumes = MediaType.APPLICATION_JSON_VALUE)
	@PreAuthorize("@localUserAuthorization.hasRole(authentication, T(com.jm.simpleorgchart.user.UserRole).ADMIN)")
	@Operation(operationId = "replaceUser")
	public UserResponse replace(
			Authentication authentication,
			@PathVariable UUID id,
			@Valid @RequestBody UserRequest request) {
		return UserResponse.from(service.replace(contexts.administrator((LocalOidcUser) authentication.getPrincipal(), null), id, request.toCommand()));
	}

	@DeleteMapping("/{id}")
	@PreAuthorize("@localUserAuthorization.hasRole(authentication, T(com.jm.simpleorgchart.user.UserRole).ADMIN)")
	@Operation(operationId = "deleteUser")
	@ApiResponse(responseCode = "204", description = "Deleted", content = @Content)
	public ResponseEntity<Void> delete(Authentication authentication, @PathVariable UUID id) {
		service.delete(contexts.administrator((LocalOidcUser) authentication.getPrincipal(), null), id);
		return ResponseEntity.noContent().build();
	}

}
