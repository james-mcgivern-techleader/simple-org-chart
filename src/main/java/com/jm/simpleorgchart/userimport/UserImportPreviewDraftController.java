package com.jm.simpleorgchart.userimport;

import java.io.IOException;
import java.net.URI;

import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;

import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.jm.simpleorgchart.importworkflow.ImportRequestBoundary;
import com.jm.simpleorgchart.importworkflow.ImportType;
import com.jm.simpleorgchart.importworkflow.ImportWorkflowResponse;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.enums.ParameterIn;
import io.swagger.v3.oas.annotations.headers.Header;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;

@RestController
@RequestMapping(value = "/api/imports/users/previews", produces = MediaType.APPLICATION_JSON_VALUE)
public class UserImportPreviewDraftController {

	private static final String ADMIN_AUTHORIZATION =
			"@localUserAuthorization.hasRole(authentication, T(com.jm.simpleorgchart.user.UserRole).ADMIN)";
	private final UserImportPreviewDraftService service;
	private final UserImportDraftResponseFactory responseFactory;

	public UserImportPreviewDraftController(
			UserImportPreviewDraftService service,
			UserImportDraftResponseFactory responseFactory) {
		this.service = service;
		this.responseFactory = responseFactory;
	}

	@PostMapping("/{previewId}/drafts")
	@PreAuthorize(ADMIN_AUTHORIZATION)
	@Operation(operationId = "returnUserImportPreviewToDraft")
	@ApiResponse(responseCode = "201", description = "Successful response",
			content = @Content(mediaType = "application/json",
					schema = @Schema(ref = "#/components/schemas/UserImportWorkflowResponse")),
			headers = @Header(name = "ETag",
					schema = @Schema(ref = "#/components/schemas/StrongEtag")))
	@Parameter(name = "If-Match", in = ParameterIn.HEADER, required = true, schema = @Schema(ref = "#/components/schemas/StrongEtag"))
	public ResponseEntity<ImportWorkflowResponse<UserImportDraftResponse, UserImportPreviewResponse>> create(
			Authentication authentication,
			@Parameter(schema = @Schema(type = "string", format = "uuid")) @PathVariable String previewId,
			HttpServletRequest request) throws IOException, ServletException {
		ImportRequestBoundary.requireEmpty(request);
		UserImportDraftResponse response = responseFactory.create(service.resume(
				ImportRequestBoundary.actor(authentication),
				ImportRequestBoundary.canonicalId(previewId),
				ImportRequestBoundary.ifMatch(request, ImportType.USERS)));
		return ResponseEntity.created(URI.create("/api/imports/users/drafts/" + response.id()))
				.header(HttpHeaders.ETAG, response.etag())
				.body(ImportWorkflowResponse.draft(response));
	}
}
