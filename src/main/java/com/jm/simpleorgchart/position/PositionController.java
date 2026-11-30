package com.jm.simpleorgchart.position;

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
import org.springframework.web.bind.annotation.RestController;

import com.jm.simpleorgchart.user.UserService;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.responses.ApiResponse;

@RestController
@RequestMapping(value = "/api/positions", produces = MediaType.APPLICATION_JSON_VALUE)
public class PositionController {

	private final PositionService positionService;
	private final UserService userService;

	public PositionController(PositionService positionService, UserService userService) {
		this.positionService = positionService;
		this.userService = userService;
	}

	@GetMapping
	@PreAuthorize("@localUserAuthorization.hasRole(authentication, T(com.jm.simpleorgchart.user.UserRole).ADMIN)")
	@Operation(operationId = "listPositions")
	public List<PositionResponse> list() {
		return positionService.listWithOccupants().stream().map(PositionResponse::from).toList();
	}

	@GetMapping("/{id}")
	@PreAuthorize("@localUserAuthorization.hasRole(authentication, T(com.jm.simpleorgchart.user.UserRole).ADMIN)")
	@Operation(operationId = "getPosition")
	public PositionResponse get(@PathVariable UUID id) {
		return response(positionService.get(id));
	}

	@PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
	@PreAuthorize("@localUserAuthorization.hasRole(authentication, T(com.jm.simpleorgchart.user.UserRole).ADMIN)")
	@Operation(operationId = "createPosition")
	@ApiResponse(responseCode = "201", description = "Created", useReturnTypeSchema = true)
	public ResponseEntity<PositionResponse> create(@Valid @RequestBody PositionRequest request) {
		PositionResponse response = response(positionService.create(request.toCommand()));
		return ResponseEntity.created(URI.create("/api/positions/" + response.id())).body(response);
	}

	@PutMapping(value = "/{id}", consumes = MediaType.APPLICATION_JSON_VALUE)
	@PreAuthorize("@localUserAuthorization.hasRole(authentication, T(com.jm.simpleorgchart.user.UserRole).ADMIN)")
	@Operation(operationId = "replacePosition")
	public PositionResponse replace(@PathVariable UUID id, @Valid @RequestBody PositionRequest request) {
		return response(positionService.replace(id, request.toCommand()));
	}

	@DeleteMapping("/{id}")
	@PreAuthorize("@localUserAuthorization.hasRole(authentication, T(com.jm.simpleorgchart.user.UserRole).ADMIN)")
	@Operation(operationId = "deletePosition")
	@ApiResponse(responseCode = "204", description = "Deleted", content = @Content)
	public ResponseEntity<Void> delete(@PathVariable UUID id) {
		positionService.delete(id);
		return ResponseEntity.noContent().build();
	}

	@PutMapping(value = "/{id}/occupant", consumes = MediaType.APPLICATION_JSON_VALUE)
	@PreAuthorize("@localUserAuthorization.hasRole(authentication, T(com.jm.simpleorgchart.user.UserRole).ADMIN)")
	@Operation(operationId = "assignPositionOccupant")
	public PositionResponse assignOccupant(
			@PathVariable UUID id,
			@Valid @RequestBody PositionOccupantRequest request) {
		userService.assignPosition(request.userId(), id);
		return response(positionService.get(id));
	}

	private PositionResponse response(Position position) {
		return PositionResponse.from(position, positionService.findOccupant(position.getId()));
	}
}
