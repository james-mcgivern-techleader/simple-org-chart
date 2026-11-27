package com.jm.simpleorgchart.orgimport;

import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.jm.simpleorgchart.importworkflow.ImportRequestBoundary;
import com.jm.simpleorgchart.importworkflow.ImportWorkflowResponse;

@RestController
@RequestMapping(value = "/api/imports/organisation/workflow", produces = MediaType.APPLICATION_JSON_VALUE)
public class OrganisationImportWorkflowController {

	private static final String ADMIN =
			"@localUserAuthorization.hasRole(authentication, T(com.jm.simpleorgchart.user.UserRole).ADMIN)";
	private final OrganisationImportDraftService service;
	private final OrganisationImportDraftResponseFactory drafts;
	private final OrganisationImportPreviewService previewService;
	private final OrganisationImportPreviewResponseFactory previews;

	public OrganisationImportWorkflowController(
			OrganisationImportDraftService service,
			OrganisationImportDraftResponseFactory drafts,
			OrganisationImportPreviewService previewService,
			OrganisationImportPreviewResponseFactory previews) {
		this.service = service;
		this.drafts = drafts;
		this.previewService = previewService;
		this.previews = previews;
	}

	@GetMapping
	@PreAuthorize(ADMIN)
	public ResponseEntity<ImportWorkflowResponse<OrganisationImportDraftResponse, OrganisationImportPreviewResponse>> get(
			Authentication authentication) {
		var workflow = service.currentWorkflow(ImportRequestBoundary.actor(authentication));
		if (workflow.isEmpty()) {
			return ResponseEntity.ok(ImportWorkflowResponse.empty());
		}
		if (workflow.orElseThrow() instanceof StoredOrganisationImportDraft draft) {
			var response = drafts.create(service.view(draft));
			return ResponseEntity.ok().header(HttpHeaders.ETAG, response.etag())
					.body(ImportWorkflowResponse.draft(response));
		}
		var response = previews.create(previewService.view(
				(StoredOrganisationImportPreview) workflow.orElseThrow()));
		return ResponseEntity.ok().header(HttpHeaders.ETAG, response.etag())
				.body(ImportWorkflowResponse.preview(response));
	}
}
