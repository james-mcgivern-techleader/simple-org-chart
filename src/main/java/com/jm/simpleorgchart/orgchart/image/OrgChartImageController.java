package com.jm.simpleorgchart.orgchart.image;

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
public class OrgChartImageController {

	private static final MediaType SVG_MEDIA_TYPE = MediaType.parseMediaType("image/svg+xml");
	private static final String CONTENT_SECURITY_POLICY =
			"default-src 'none'; style-src 'unsafe-inline'; sandbox";

	private final OrgChartImageService service;

	public OrgChartImageController(OrgChartImageService service) {
		this.service = service;
	}

	@GetMapping(value = "/api/org-chart/image.svg", produces = "image/svg+xml")
	@PreAuthorize("@localUserAuthorization.hasRole(authentication, T(com.jm.simpleorgchart.user.UserRole).USER)")
	@Operation(operationId = "renderOrgChartImage")
	@ApiResponse(responseCode = "200", description = "Rendered SVG image",
			content = @Content(mediaType = "image/svg+xml", schema = @Schema(type = "string", format = "binary")))
	public ResponseEntity<byte[]> getImage() {
		return ResponseEntity.ok()
				.contentType(SVG_MEDIA_TYPE)
				.header(HttpHeaders.CACHE_CONTROL, "private, no-store")
				.header("X-Content-Type-Options", "nosniff")
				.header("Content-Security-Policy", CONTENT_SECURITY_POLICY)
				.body(service.renderSvg());
	}
}
