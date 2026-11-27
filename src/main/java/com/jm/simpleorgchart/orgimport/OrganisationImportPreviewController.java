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
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.context.request.WebRequest;

import com.jm.simpleorgchart.importworkflow.ImportRequestBoundary;
import com.jm.simpleorgchart.importworkflow.ImportType;
import com.jm.simpleorgchart.importworkflow.ImportWorkflowResponse;

@RestController
@RequestMapping(value = "/api/imports/organisation/previews", produces = MediaType.APPLICATION_JSON_VALUE)
public class OrganisationImportPreviewController {

	private static final String ADMIN =
			"@localUserAuthorization.hasRole(authentication, T(com.jm.simpleorgchart.user.UserRole).ADMIN)";
	private final OrganisationImportPreviewService service;
	private final OrganisationImportConfirmationService confirmation;
	private final OrganisationImportDraftResponseFactory drafts;
	private final OrganisationImportPreviewResponseFactory previews;

	public OrganisationImportPreviewController(
			OrganisationImportPreviewService service,
			OrganisationImportDraftResponseFactory drafts,
			OrganisationImportPreviewResponseFactory previews,
			OrganisationImportConfirmationService confirmation) {
		this.service = service;
		this.confirmation = confirmation;
		this.drafts = drafts;
		this.previews = previews;
	}

	@GetMapping("/{previewId}")
	@PreAuthorize(ADMIN)
	public ResponseEntity<ImportWorkflowResponse<OrganisationImportDraftResponse, OrganisationImportPreviewResponse>> get(
			Authentication authentication,
			@PathVariable String previewId,
			WebRequest request) {
		var response = previews.create(service.get(
				ImportRequestBoundary.actor(authentication), ImportRequestBoundary.canonicalId(previewId)));
		if (request.checkNotModified(response.etag())) {
			return ResponseEntity.status(HttpStatus.NOT_MODIFIED).eTag(response.etag()).build();
		}
		return ResponseEntity.ok().eTag(response.etag()).body(ImportWorkflowResponse.preview(response));
	}

	@PostMapping("/{previewId}/revalidations")
	@PreAuthorize(ADMIN)
	public ResponseEntity<ImportWorkflowResponse<OrganisationImportDraftResponse, OrganisationImportPreviewResponse>> revalidate(
			Authentication authentication,
			@PathVariable String previewId,
			HttpServletRequest request) throws IOException, ServletException {
		ImportRequestBoundary.requireEmpty(request);
		var result = service.revalidate(
				ImportRequestBoundary.actor(authentication),
				ImportRequestBoundary.canonicalId(previewId),
				OrganisationImportPreviewEtag.parse(
						ImportRequestBoundary.ifMatch(request, ImportType.ORGANISATION).value()));
		if (result instanceof StoredOrganisationImportDraft draft) {
			var response = drafts.create(new OrganisationImportDraftView(draft));
			return ResponseEntity.created(URI.create("/api/imports/organisation/drafts/" + response.id()))
					.header(HttpHeaders.ETAG, response.etag())
					.body(ImportWorkflowResponse.draft(response));
		}
		var response = previews.create(service.view((StoredOrganisationImportPreview) result));
		return ResponseEntity.created(URI.create("/api/imports/organisation/previews/" + response.id()))
				.header(HttpHeaders.ETAG, response.etag())
				.body(ImportWorkflowResponse.preview(response));
	}

	@PostMapping("/{previewId}/confirmations")
	@PreAuthorize(ADMIN)
	public ResponseEntity<OrganisationImportConfirmationResponse> confirm(
			Authentication authentication,
			@PathVariable String previewId,
			HttpServletRequest request) throws IOException, ServletException {
		ImportRequestBoundary.requireEmpty(request);
		var result = confirmation.confirm(
				ImportRequestBoundary.actor(authentication),
				ImportRequestBoundary.canonicalId(previewId),
				ImportRequestBoundary.idempotencyKey(request),
				ImportRequestBoundary.ifMatch(request, ImportType.ORGANISATION));
		return ResponseEntity.ok(OrganisationImportConfirmationResponse.from(result));
	}
}
