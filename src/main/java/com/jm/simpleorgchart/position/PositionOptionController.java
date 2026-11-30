package com.jm.simpleorgchart.position;

import java.util.List;
import org.springframework.http.MediaType;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import io.swagger.v3.oas.annotations.Operation;

@RestController
public class PositionOptionController {
	private final PositionOptionRepository repository;
	public PositionOptionController(PositionOptionRepository repository) { this.repository = repository; }
	@GetMapping(value = "/api/position-options", produces = MediaType.APPLICATION_JSON_VALUE)
	@PreAuthorize("@localUserAuthorization.hasRole(authentication, T(com.jm.simpleorgchart.user.UserRole).USER)")
	@Operation(operationId = "listPositionOptions")
	public List<PositionOptionResponse> list() { return repository.list(); }
	@GetMapping(value = "/api/setup/position-options", produces = MediaType.APPLICATION_JSON_VALUE)
	@PreAuthorize("@applicationSetupAuthorization.canRunSetup(authentication)")
	@Operation(operationId = "listSetupPositionOptions")
	public List<PositionOptionResponse> listForSetupOwner() { return repository.list(); }
}
