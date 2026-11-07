package com.jm.simpleorgchart.orgimport;

import static com.jm.simpleorgchart.orgimport.OrganisationImportRequestBoundary.*;
import java.io.IOException;
import java.net.URI;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.*;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping(value = "/api/organisation-import-drafts", produces = MediaType.APPLICATION_JSON_VALUE)
public class OrganisationImportDraftPreviewController {
	private final OrganisationImportPreviewService service;
	private final OrganisationImportDraftResponseFactory drafts;
	private final OrganisationImportPreviewResponseFactory previews;
	public OrganisationImportDraftPreviewController(OrganisationImportPreviewService service, OrganisationImportDraftResponseFactory drafts,
			OrganisationImportPreviewResponseFactory previews) { this.service = service; this.drafts = drafts; this.previews = previews; }
	@PostMapping("/{draftId}/previews") @PreAuthorize(ADMIN)
	public ResponseEntity<?> generate(Authentication authentication, @PathVariable String draftId,
			@RequestHeader(value = HttpHeaders.IF_MATCH, required = false) String ifMatch, HttpServletRequest request) throws IOException, ServletException {
		var tag = OrganisationImportDraftEtag.parse(requireIfMatch(ifMatch));
		requireEmpty(request);
		var result = service.generate(actor(authentication), id(draftId), tag);
		if (result instanceof StoredOrganisationImportDraft draft) {
			var response = drafts.create(new OrganisationImportDraftView(draft));
			return ResponseEntity.status(HttpStatus.UNPROCESSABLE_CONTENT).eTag(response.etag()).body(response);
		}
		var response = previews.create(service.view((StoredOrganisationImportPreview) result));
		return ResponseEntity.created(URI.create("/api/organisation-import-previews/" + response.id())).eTag(response.etag()).body(response);
	}
}
