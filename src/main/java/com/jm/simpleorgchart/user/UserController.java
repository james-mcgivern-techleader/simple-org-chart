package com.jm.simpleorgchart.user;

import java.net.URI;
import java.util.List;
import java.util.UUID;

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
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping(value = "/api/users", produces = MediaType.APPLICATION_JSON_VALUE)
public class UserController {

	private final UserService service;

	public UserController(UserService service) {
		this.service = service;
	}

	@PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
	@PreAuthorize("@localUserAuthorization.hasRole(authentication, T(com.jm.simpleorgchart.user.UserRole).ADMIN)")
	public ResponseEntity<UserResponse> create(@Valid @RequestBody UserRequest request) {
		UserResponse response = UserResponse.from(service.create(request.toCommand()));
		return ResponseEntity.created(URI.create("/api/users/" + response.id())).body(response);
	}

	@GetMapping("/{id}")
	public UserResponse get(@PathVariable UUID id) {
		return UserResponse.from(service.get(id));
	}

	@GetMapping("/search")
	@PreAuthorize("@localUserAuthorization.hasRole(authentication, T(com.jm.simpleorgchart.user.UserRole).USER)")
	public List<UserSearchResponse> search(@RequestParam String query) {
		return service.search(UserSearchQuery.of(query)).stream().map(UserSearchResponse::from).toList();
	}

	@GetMapping
	public List<UserResponse> list() {
		return service.list().stream().map(UserResponse::from).toList();
	}

	@GetMapping("/tree")
	public List<UserTreeResponse> getUserTree() {
		return service.getUserTree().stream().map(UserTreeResponse::from).toList();
	}

	@PutMapping(value = "/{id}", consumes = MediaType.APPLICATION_JSON_VALUE)
	@PreAuthorize("@localUserAuthorization.hasRole(authentication, T(com.jm.simpleorgchart.user.UserRole).ADMIN)")
	public UserResponse replace(@PathVariable UUID id, @Valid @RequestBody UserRequest request) {
		return UserResponse.from(service.replace(id, request.toCommand()));
	}

	@DeleteMapping("/{id}")
	@PreAuthorize("@localUserAuthorization.hasRole(authentication, T(com.jm.simpleorgchart.user.UserRole).ADMIN)")
	public ResponseEntity<Void> delete(@PathVariable UUID id) {
		service.delete(id);
		return ResponseEntity.noContent().build();
	}
}
