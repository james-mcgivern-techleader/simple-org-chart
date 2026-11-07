package com.jm.simpleorgchart.orgimport;

import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import com.jm.simpleorgchart.auth.LocalOidcUser;

@RestController
@RequestMapping(value = "/api/organisation-import-workflow", produces = MediaType.APPLICATION_JSON_VALUE)
public class OrganisationImportWorkflowController {
	private final OrganisationImportDraftService service;
	private final OrganisationImportDraftResponseFactory responseFactory;
	private final OrganisationImportPreviewService previews;
	private final OrganisationImportPreviewResponseFactory previewResponseFactory;
	public OrganisationImportWorkflowController(OrganisationImportDraftService service, OrganisationImportDraftResponseFactory responseFactory, OrganisationImportPreviewService previews, OrganisationImportPreviewResponseFactory previewResponseFactory) {
		this.service = service;
		this.responseFactory = responseFactory;
		this.previews = previews;
		this.previewResponseFactory = previewResponseFactory;
	}

	@GetMapping
	@PreAuthorize("@localUserAuthorization.hasRole(authentication, T(com.jm.simpleorgchart.user.UserRole).ADMIN)")
	public ResponseEntity<?> get(Authentication authentication) {
		var workflow = service.currentWorkflow(((LocalOidcUser) authentication.getPrincipal()).localUserId());
		if (workflow.isEmpty()) return ResponseEntity.noContent().build();
		if (workflow.get() instanceof StoredOrganisationImportDraft draft) {
			return ResponseEntity.ok(new DraftWorkflowResponse(Kind.DRAFT, responseFactory.create(service.view(draft))));
		}
		return ResponseEntity.ok(new PreviewWorkflowResponse(Kind.PREVIEW, previewResponseFactory.create(previews.view((StoredOrganisationImportPreview) workflow.get()))));
	}

	public enum Kind { DRAFT, PREVIEW }
	public record PreviewWorkflowResponse(Kind kind, OrganisationImportPreviewResponse preview) { }
	public record DraftWorkflowResponse(Kind kind, OrganisationImportDraftResponse draft) { }
}
