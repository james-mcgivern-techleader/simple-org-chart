package com.jm.simpleorgchart.orgimport;

import java.time.Clock;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;

import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;

@RestController
public class OrganisationExportController {

	private static final MediaType JSON_UTF8 = MediaType.parseMediaType("application/json; charset=UTF-8");
	private static final DateTimeFormatter FILENAME_TIMESTAMP = DateTimeFormatter
			.ofPattern("uuuu-MM-dd'T'HHmmss'Z'")
			.withZone(ZoneOffset.UTC);

	private final OrganisationExportService service;
	private final Clock clock;

	public OrganisationExportController(OrganisationExportService service, Clock clock) {
		this.service = service;
		this.clock = clock;
	}

	@GetMapping(value = "/api/organisation-export", produces = "application/json")
	@PreAuthorize("@applicationSetupAuthorization.canMutateNormally(authentication) "
			+ "and @localUserAuthorization.hasRole(authentication, T(com.jm.simpleorgchart.user.UserRole).ADMIN)")
	@Operation(operationId = "exportOrganisation")
	@ApiResponse(responseCode = "200", description = "Portable organisation JSON",
			content = @Content(mediaType = "application/json",
					schema = @Schema(implementation = com.jm.simpleorgchart.orgimport.OrganisationDocumentV1.class)))
	public ResponseEntity<byte[]> export() {
		String filename = "simple-org-chart-" + FILENAME_TIMESTAMP.format(clock.instant()) + ".json";
		return ResponseEntity.ok()
				.contentType(JSON_UTF8)
				.header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + filename + "\"")
				.header(HttpHeaders.CACHE_CONTROL, "no-store")
				.body(service.export());
	}
}
