package com.jm.simpleorgchart.team;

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
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.responses.ApiResponse;

@RestController
@RequestMapping(value = "/api/teams", produces = MediaType.APPLICATION_JSON_VALUE)
public class TeamController {

	private final TeamService service;
	private final OrganisationChangeContextFactory contexts;

	public TeamController(TeamService service, OrganisationChangeContextFactory contexts) {
		this.service = service;
		this.contexts = contexts;
	}

	@PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
	@PreAuthorize("@localUserAuthorization.hasRole(authentication, T(com.jm.simpleorgchart.user.UserRole).ADMIN)")
	@Operation(operationId = "createTeam")
	@ApiResponse(responseCode = "201", description = "Created", useReturnTypeSchema = true)
	public ResponseEntity<TeamResponse> create(Authentication authentication, @Valid @RequestBody TeamRequest request) {
		TeamResponse response = TeamResponse.from(service.create(contexts.administrator((LocalOidcUser) authentication.getPrincipal(), null), request.name(), request.colour()));
		return ResponseEntity.created(URI.create("/api/teams/" + response.id())).body(response);
	}

	@GetMapping("/search")
	@PreAuthorize("@localUserAuthorization.hasRole(authentication, T(com.jm.simpleorgchart.user.UserRole).USER)")
	@Operation(operationId = "searchTeams")
	public List<TeamResponse> search(@RequestParam String query) {
		return service.search(TeamSearchQuery.of(query)).stream().map(TeamResponse::from).toList();
	}

	@GetMapping("/{id}")
	@Operation(operationId = "getTeam")
	public TeamResponse get(@PathVariable UUID id) {
		return TeamResponse.from(service.get(id));
	}

	@GetMapping
	@Operation(operationId = "listTeams")
	public List<TeamListResponse> list() {
		return service.listWithTeamSize().stream().map(TeamListResponse::from).toList();
	}

	@PutMapping(value = "/{id}", consumes = MediaType.APPLICATION_JSON_VALUE)
	@PreAuthorize("@localUserAuthorization.hasRole(authentication, T(com.jm.simpleorgchart.user.UserRole).ADMIN)")
	@Operation(operationId = "replaceTeam")
	public TeamResponse replace(Authentication authentication, @PathVariable UUID id, @Valid @RequestBody TeamRequest request) {
		return TeamResponse.from(service.replace(contexts.administrator((LocalOidcUser) authentication.getPrincipal(), null), id, request.name(), request.colour()));
	}

	@DeleteMapping("/{id}")
	@PreAuthorize("@localUserAuthorization.hasRole(authentication, T(com.jm.simpleorgchart.user.UserRole).ADMIN)")
	@Operation(operationId = "deleteTeam")
	@ApiResponse(responseCode = "204", description = "Deleted", content = @Content)
	public ResponseEntity<Void> delete(Authentication authentication, @PathVariable UUID id) {
		service.delete(contexts.administrator((LocalOidcUser) authentication.getPrincipal(), null), id);
		return ResponseEntity.noContent().build();
	}
}
