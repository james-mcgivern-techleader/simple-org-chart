package com.jm.simpleorgchart.userimport;

import java.io.IOException;
import java.net.URI;

import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;

import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.context.request.WebRequest;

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
public class UserImportPreviewController {

	private static final String ADMIN_AUTHORIZATION =
			"@localUserAuthorization.hasRole(authentication, T(com.jm.simpleorgchart.user.UserRole).ADMIN)";
	private final UserImportPreviewService service;
	private final UserImportPreviewResponseFactory responseFactory;
	private final UserImportConfirmationService confirmationService;

	public UserImportPreviewController(
			UserImportPreviewService service,
			UserImportPreviewResponseFactory responseFactory,
			UserImportConfirmationService confirmationService) {
		this.service = service;
		this.responseFactory = responseFactory;
		this.confirmationService = confirmationService;
	}

	@GetMapping("/{previewId}")
	@PreAuthorize(ADMIN_AUTHORIZATION)
	@Operation(operationId = "getUserImportPreview")
	@ApiResponse(responseCode = "200", description = "Successful response",
			content = @Content(mediaType = "application/json",
					schema = @Schema(ref = "#/components/schemas/UserImportWorkflowResponse")),
			headers = @Header(name = "ETag",
					schema = @Schema(ref = "#/components/schemas/StrongEtag")))
	@ApiResponse(responseCode = "304", description = "Not modified",
			content = @Content,
			headers = @Header(name = "ETag",
					schema = @Schema(ref = "#/components/schemas/StrongEtag")))
	@Parameter(name = "If-None-Match", in = ParameterIn.HEADER, schema = @Schema(type = "string"))
	public ResponseEntity<ImportWorkflowResponse<UserImportDraftResponse, UserImportPreviewResponse>> get(
			Authentication authentication,
			@Parameter(schema = @Schema(type = "string", format = "uuid")) @PathVariable String previewId,
			WebRequest request) {
		UserImportPreviewResponse response = responseFactory.create(service.get(
				ImportRequestBoundary.actor(authentication), ImportRequestBoundary.canonicalId(previewId)));
		if (request.checkNotModified(response.etag())) {
			return ResponseEntity.status(HttpStatus.NOT_MODIFIED).eTag(response.etag()).build();
		}
		return ResponseEntity.ok().eTag(response.etag()).body(ImportWorkflowResponse.preview(response));
	}

	@PostMapping("/{previewId}/revalidations")
	@PreAuthorize(ADMIN_AUTHORIZATION)
	@Operation(operationId = "revalidateUserImportPreview")
	@ApiResponse(responseCode = "201", description = "Successful response",
			content = @Content(mediaType = "application/json",
					schema = @Schema(ref = "#/components/schemas/UserImportWorkflowResponse")),
			headers = @Header(name = "ETag",
					schema = @Schema(ref = "#/components/schemas/StrongEtag")))
	@Parameter(name = "If-Match", in = ParameterIn.HEADER, required = true, schema = @Schema(ref = "#/components/schemas/StrongEtag"))
	public ResponseEntity<ImportWorkflowResponse<UserImportDraftResponse, UserImportPreviewResponse>> revalidate(
			Authentication authentication,
			@Parameter(schema = @Schema(type = "string", format = "uuid")) @PathVariable String previewId,
			HttpServletRequest request) throws IOException, ServletException {
		ImportRequestBoundary.requireEmpty(request);
		UserImportPreviewView view = service.revalidate(
				ImportRequestBoundary.actor(authentication),
				ImportRequestBoundary.canonicalId(previewId),
				ImportRequestBoundary.ifMatch(request, ImportType.USERS));
		return created(responseFactory.create(view));
	}

	@PostMapping("/{previewId}/confirmations")
	@PreAuthorize(ADMIN_AUTHORIZATION)
	@Operation(operationId = "confirmUserImportPreview")
	@ApiResponse(responseCode = "200", description = "Successful response",
			content = @Content(mediaType = "application/json",
					schema = @Schema(ref = "#/components/schemas/UserImportConfirmationResponse")))
	@Parameter(name = "If-Match", in = ParameterIn.HEADER, required = true, schema = @Schema(ref = "#/components/schemas/StrongEtag"))
	@Parameter(name = "Idempotency-Key", in = ParameterIn.HEADER, required = true, schema = @Schema(ref = "#/components/schemas/ImportIdempotencyKey"))
	public ResponseEntity<UserImportConfirmationResponse> confirm(
			Authentication authentication,
			@Parameter(schema = @Schema(type = "string", format = "uuid")) @PathVariable String previewId,
			HttpServletRequest request) throws IOException, ServletException {
		ImportRequestBoundary.requireEmpty(request);
		UserImportConfirmationAudit.markServiceInvoked(request);
		UserImportConfirmationResult result = confirmationService.confirm(
				ImportRequestBoundary.actor(authentication),
				ImportRequestBoundary.canonicalId(previewId),
				ImportRequestBoundary.idempotencyKey(request),
				ImportRequestBoundary.ifMatch(request, ImportType.USERS));
		return ResponseEntity.ok(UserImportConfirmationResponse.from(result));
	}

	private static ResponseEntity<ImportWorkflowResponse<UserImportDraftResponse, UserImportPreviewResponse>> created(
			UserImportPreviewResponse response) {
		return ResponseEntity.created(URI.create("/api/imports/users/previews/" + response.id()))
				.header(HttpHeaders.ETAG, response.etag())
				.body(ImportWorkflowResponse.preview(response));
	}
}
