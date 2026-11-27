package com.jm.simpleorgchart.orgimport;

import com.jm.simpleorgchart.importworkflow.StrongEtag;
import com.jm.simpleorgchart.importworkflow.ImportIdempotencyKey;

import static com.jm.simpleorgchart.orgimport.OrganisationImportRequestBoundary.*;
import java.io.IOException;
import java.net.URI;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.*;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.context.request.WebRequest;

@RestController
@RequestMapping(value = "/api/organisation-import-previews", produces = MediaType.APPLICATION_JSON_VALUE)
public class OrganisationImportPreviewController {
	private final OrganisationImportPreviewService service;
	private final OrganisationImportConfirmationService confirmation;
	private final OrganisationImportDraftResponseFactory drafts;
	private final OrganisationImportPreviewResponseFactory previews;
	public OrganisationImportPreviewController(OrganisationImportPreviewService service, OrganisationImportDraftResponseFactory drafts,
			OrganisationImportPreviewResponseFactory previews, OrganisationImportConfirmationService confirmation) { this.confirmation = confirmation; this.service = service; this.drafts = drafts; this.previews = previews; }
	@PostMapping("/{previewId}/confirmation") @PreAuthorize(ADMIN)
	public OrganisationImportConfirmationResult confirm(Authentication authentication, @PathVariable String previewId,
			HttpServletRequest request) throws IOException, ServletException {
		requireEmpty(request);
		var tag = StrongEtag.parse(OrganisationImportConfirmationBoundaryFilter.singleHeader(request, "If-Match", true));
		var key = ImportIdempotencyKey.parse(OrganisationImportConfirmationBoundaryFilter.singleHeader(request, "Idempotency-Key", false));
		return confirmation.confirm(actor(authentication), id(previewId), key, tag);
	}

	@GetMapping("/{previewId}") @PreAuthorize(ADMIN)
	public ResponseEntity<OrganisationImportPreviewResponse> get(Authentication authentication, @PathVariable String previewId, WebRequest request) {
		var response = previews.create(service.get(actor(authentication), id(previewId)));
		if (request.checkNotModified(response.etag())) return ResponseEntity.status(HttpStatus.NOT_MODIFIED).eTag(response.etag()).build();
		return ResponseEntity.ok().eTag(response.etag()).body(response);
	}
	@PostMapping("/{previewId}/revalidations") @PreAuthorize(ADMIN)
	public ResponseEntity<?> revalidate(Authentication authentication, @PathVariable String previewId,
			@RequestHeader(value = HttpHeaders.IF_MATCH, required = false) String ifMatch, HttpServletRequest request) throws IOException, ServletException {
		var tag = OrganisationImportPreviewEtag.parse(requireIfMatch(ifMatch));
		requireEmpty(request);
		var result = service.revalidate(actor(authentication), id(previewId), tag);
		if (result instanceof StoredOrganisationImportDraft draft) {
			var response = drafts.create(new OrganisationImportDraftView(draft));
			return ResponseEntity.created(URI.create("/api/organisation-import-drafts/" + response.id())).eTag(response.etag())
					.body(new OrganisationImportWorkflowController.DraftWorkflowResponse(OrganisationImportWorkflowController.Kind.DRAFT, response));
		}
		var response = previews.create(service.view((StoredOrganisationImportPreview) result));
		return ResponseEntity.created(URI.create("/api/organisation-import-previews/" + response.id())).eTag(response.etag())
				.body(new OrganisationImportWorkflowController.PreviewWorkflowResponse(OrganisationImportWorkflowController.Kind.PREVIEW, response));
	}
}
