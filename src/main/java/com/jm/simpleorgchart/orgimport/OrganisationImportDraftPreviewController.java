package com.jm.simpleorgchart.orgimport;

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
@RequestMapping(value = "/api/imports/organisation/drafts", produces = MediaType.APPLICATION_JSON_VALUE)
public class OrganisationImportDraftPreviewController {

	private static final String ADMIN =
			"@localUserAuthorization.hasRole(authentication, T(com.jm.simpleorgchart.user.UserRole).ADMIN)";
	private final OrganisationImportPreviewService service;
	private final OrganisationImportDraftResponseFactory drafts;
	private final OrganisationImportPreviewResponseFactory previews;

	public OrganisationImportDraftPreviewController(
			OrganisationImportPreviewService service,
			OrganisationImportDraftResponseFactory drafts,
			OrganisationImportPreviewResponseFactory previews) {
		this.service = service;
		this.drafts = drafts;
		this.previews = previews;
	}

	@PostMapping("/{draftId}/previews")
	@PreAuthorize(ADMIN)
	@Operation(operationId = "createOrganisationImportPreview")
	@ApiResponse(responseCode = "201", description = "Successful response",
			content = @Content(mediaType = "application/json",
					schema = @Schema(ref = "#/components/schemas/OrganisationImportWorkflowResponse")),
			headers = @Header(name = "ETag",
					schema = @Schema(ref = "#/components/schemas/StrongEtag")))
	@Parameter(name = "If-Match", in = ParameterIn.HEADER, required = true, schema = @Schema(ref = "#/components/schemas/StrongEtag"))
	public ResponseEntity<?> generate(
			Authentication authentication,
			@Parameter(schema = @Schema(type = "string", format = "uuid")) @PathVariable String draftId,
			HttpServletRequest request) throws IOException, ServletException {
		ImportRequestBoundary.requireEmpty(request);
		var result = service.generate(
				ImportRequestBoundary.actor(authentication),
				ImportRequestBoundary.canonicalId(draftId),
				OrganisationImportDraftEtag.parse(
						ImportRequestBoundary.ifMatch(request, ImportType.ORGANISATION).value()));
		if (result instanceof StoredOrganisationImportDraft draft) {
			var response = drafts.create(new OrganisationImportDraftView(draft));
			return ResponseEntity.status(HttpStatus.UNPROCESSABLE_CONTENT)
					.header(HttpHeaders.ETAG, response.etag())
					.body(new ImportApiError<>(422, "IMPORT_DRAFT_INVALID",
							"Organisation import draft is invalid", request.getRequestURI(), null,
							ImportWorkflowResponse.draft(response)));
		}
		var response = previews.create(service.view((StoredOrganisationImportPreview) result));
		return ResponseEntity.created(URI.create("/api/imports/organisation/previews/" + response.id()))
				.header(HttpHeaders.ETAG, response.etag())
				.body(ImportWorkflowResponse.preview(response));
	}
}
