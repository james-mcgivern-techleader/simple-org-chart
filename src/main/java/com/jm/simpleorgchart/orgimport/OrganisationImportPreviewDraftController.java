package com.jm.simpleorgchart.orgimport;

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

@RestController
@RequestMapping(value = "/api/imports/organisation/previews", produces = MediaType.APPLICATION_JSON_VALUE)
public class OrganisationImportPreviewDraftController {

	private static final String ADMIN =
			"@localUserAuthorization.hasRole(authentication, T(com.jm.simpleorgchart.user.UserRole).ADMIN)";
	private final OrganisationImportPreviewService service;
	private final OrganisationImportDraftResponseFactory drafts;

	public OrganisationImportPreviewDraftController(
			OrganisationImportPreviewService service,
			OrganisationImportDraftResponseFactory drafts) {
		this.service = service;
		this.drafts = drafts;
	}

	@PostMapping("/{previewId}/drafts")
	@PreAuthorize(ADMIN)
	public ResponseEntity<ImportWorkflowResponse<OrganisationImportDraftResponse, OrganisationImportPreviewResponse>> returnToDraft(
			Authentication authentication,
			@PathVariable String previewId,
			HttpServletRequest request) throws IOException, ServletException {
		ImportRequestBoundary.requireEmpty(request);
		var response = drafts.create(service.returnToDraft(
				ImportRequestBoundary.actor(authentication),
				ImportRequestBoundary.canonicalId(previewId),
				OrganisationImportPreviewEtag.parse(
						ImportRequestBoundary.ifMatch(request, ImportType.ORGANISATION).value())));
		return ResponseEntity.created(URI.create("/api/imports/organisation/drafts/" + response.id()))
				.header(HttpHeaders.ETAG, response.etag())
				.body(ImportWorkflowResponse.draft(response));
	}
}
