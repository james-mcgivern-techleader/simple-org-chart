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
@RequestMapping(value = "/api/organisation-import-previews", produces = MediaType.APPLICATION_JSON_VALUE)
public class OrganisationImportPreviewDraftController {
	private final OrganisationImportPreviewService service;
	private final OrganisationImportDraftResponseFactory drafts;
	public OrganisationImportPreviewDraftController(OrganisationImportPreviewService service, OrganisationImportDraftResponseFactory drafts) {
		this.service = service; this.drafts = drafts;
	}
	@PostMapping("/{previewId}/drafts") @PreAuthorize(ADMIN)
	public ResponseEntity<OrganisationImportDraftResponse> returnToDraft(Authentication authentication, @PathVariable String previewId,
			@RequestHeader(value = HttpHeaders.IF_MATCH, required = false) String ifMatch, HttpServletRequest request) throws IOException, ServletException {
		var tag = OrganisationImportPreviewEtag.parse(requireIfMatch(ifMatch));
		requireEmpty(request);
		var response = drafts.create(service.returnToDraft(actor(authentication), id(previewId), tag));
		return ResponseEntity.created(URI.create("/api/organisation-import-drafts/" + response.id())).eTag(response.etag()).body(response);
	}
}
