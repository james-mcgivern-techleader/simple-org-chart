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
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.jm.simpleorgchart.importworkflow.ImportApiError;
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
@RequestMapping(value = "/api/imports/users/drafts", produces = MediaType.APPLICATION_JSON_VALUE)
public class UserImportDraftPreviewController {

	private static final String ADMIN_AUTHORIZATION =
			"@localUserAuthorization.hasRole(authentication, T(com.jm.simpleorgchart.user.UserRole).ADMIN)";
	private final UserImportDraftPreviewService service;
	private final UserImportDraftResponseFactory draftResponseFactory;
	private final UserImportPreviewResponseFactory previewResponseFactory;

	public UserImportDraftPreviewController(
			UserImportDraftPreviewService service,
			UserImportDraftResponseFactory draftResponseFactory,
			UserImportPreviewResponseFactory previewResponseFactory) {
		this.service = service;
		this.draftResponseFactory = draftResponseFactory;
		this.previewResponseFactory = previewResponseFactory;
	}

	@PostMapping("/{draftId}/previews")
	@PreAuthorize(ADMIN_AUTHORIZATION)
	@Operation(operationId = "createUserImportPreview")
	@ApiResponse(responseCode = "201", description = "Successful response",
			content = @Content(mediaType = "application/json",
					schema = @Schema(ref = "#/components/schemas/UserImportWorkflowResponse")),
			headers = @Header(name = "ETag",
					schema = @Schema(ref = "#/components/schemas/StrongEtag")))
	@Parameter(name = "If-Match", in = ParameterIn.HEADER, required = true, schema = @Schema(ref = "#/components/schemas/StrongEtag"))
	public ResponseEntity<?> generate(
			Authentication authentication,
			@Parameter(schema = @Schema(type = "string", format = "uuid")) @PathVariable String draftId,
			HttpServletRequest request) throws IOException, ServletException {
		ImportRequestBoundary.requireEmpty(request);
		var id = ImportRequestBoundary.canonicalId(draftId);
		var ifMatch = UserImportDraftEtag.parse(
				ImportRequestBoundary.ifMatch(request, ImportType.USERS).value());
		return switch (service.generate(ImportRequestBoundary.actor(authentication), id, ifMatch)) {
			case UserImportDraftPreviewResult.Created created -> created(created.preview());
			case UserImportDraftPreviewResult.MappingRejected rejected -> rejected(rejected.draft(), request);
		};
	}

	private ResponseEntity<ImportWorkflowResponse<UserImportDraftResponse, UserImportPreviewResponse>> created(
			UserImportPreviewView view) {
		UserImportPreviewResponse response = previewResponseFactory.create(view);
		return ResponseEntity.created(URI.create("/api/imports/users/previews/" + response.id()))
				.header(HttpHeaders.ETAG, response.etag())
				.body(ImportWorkflowResponse.preview(response));
	}

	private ResponseEntity<ImportApiError<Void, UserImportDraftResponse, UserImportPreviewResponse>> rejected(
			UserImportDraftView view,
			HttpServletRequest request) {
		UserImportDraftResponse response = draftResponseFactory.create(view);
		return ResponseEntity.status(HttpStatus.UNPROCESSABLE_CONTENT)
				.header(HttpHeaders.ETAG, response.etag())
				.body(new ImportApiError<>(422, "IMPORT_DRAFT_INVALID", "User import draft is invalid",
						request.getRequestURI(), null, ImportWorkflowResponse.draft(response)));
	}
}
