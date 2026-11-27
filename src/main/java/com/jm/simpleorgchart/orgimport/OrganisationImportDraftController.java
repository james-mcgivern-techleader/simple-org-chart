package com.jm.simpleorgchart.orgimport;

import java.io.IOException;
import java.net.URI;
import java.util.List;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.multipart.MultipartHttpServletRequest;

import com.jm.simpleorgchart.importworkflow.ImportRequestBoundary;
import com.jm.simpleorgchart.importworkflow.ImportType;
import com.jm.simpleorgchart.importworkflow.ImportWorkflowResponse;

@RestController
@RequestMapping(value = "/api/imports/organisation/drafts", produces = MediaType.APPLICATION_JSON_VALUE)
public class OrganisationImportDraftController {

	private static final String ADMIN =
			"@localUserAuthorization.hasRole(authentication, T(com.jm.simpleorgchart.user.UserRole).ADMIN)";
	private final OrganisationImportDraftService service;
	private final OrganisationImportDraftResponseFactory responseFactory;

	public OrganisationImportDraftController(
			OrganisationImportDraftService service,
			OrganisationImportDraftResponseFactory responseFactory) {
		this.service = service;
		this.responseFactory = responseFactory;
	}

	@PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
	@PreAuthorize(ADMIN)
	public ResponseEntity<ImportWorkflowResponse<OrganisationImportDraftResponse, OrganisationImportPreviewResponse>> create(
			Authentication authentication,
			MultipartHttpServletRequest servletRequest,
			@RequestPart("file") MultipartFile file,
			@Valid @RequestPart("settings") CreateRequest settings) throws IOException {
		ImportRequestBoundary.requireUpload(servletRequest);
		var response = responseFactory.create(service.create(
				ImportRequestBoundary.actor(authentication), file.getBytes(), settings.existingEmailStrategy()));
		return ResponseEntity.created(URI.create("/api/imports/organisation/drafts/" + response.id()))
				.header(HttpHeaders.ETAG, response.etag())
				.body(ImportWorkflowResponse.draft(response));
	}

	@GetMapping("/{draftId}")
	@PreAuthorize(ADMIN)
	public ResponseEntity<ImportWorkflowResponse<OrganisationImportDraftResponse, OrganisationImportPreviewResponse>> get(
			Authentication authentication,
			@PathVariable String draftId,
			WebRequest request) {
		var response = responseFactory.create(service.get(
				ImportRequestBoundary.actor(authentication), ImportRequestBoundary.canonicalId(draftId)));
		if (request.checkNotModified(response.etag())) {
			return ResponseEntity.status(HttpStatus.NOT_MODIFIED).eTag(response.etag()).build();
		}
		return ResponseEntity.ok().eTag(response.etag()).body(ImportWorkflowResponse.draft(response));
	}

	@PutMapping(value = "/{draftId}", consumes = MediaType.APPLICATION_JSON_VALUE)
	@PreAuthorize(ADMIN)
	public ResponseEntity<ImportWorkflowResponse<OrganisationImportDraftResponse, OrganisationImportPreviewResponse>> updateResolutions(
			Authentication authentication,
			@PathVariable String draftId,
			@Valid @RequestBody ResolutionsRequest settings,
			HttpServletRequest request) {
		var response = responseFactory.create(service.updateResolutions(
				ImportRequestBoundary.actor(authentication),
				ImportRequestBoundary.canonicalId(draftId),
				OrganisationImportDraftEtag.parse(
						ImportRequestBoundary.ifMatch(request, ImportType.ORGANISATION).value()),
				settings.existingEmailStrategy(),
				settings.teamColourDecisions()));
		return ResponseEntity.ok().eTag(response.etag()).body(ImportWorkflowResponse.draft(response));
	}

	public record CreateRequest(@NotNull OrganisationExistingEmailStrategy existingEmailStrategy) {
	}

	public record ResolutionsRequest(
			@NotNull OrganisationExistingEmailStrategy existingEmailStrategy,
			@NotNull @Size(max = 1000) List<@NotNull TeamColourDecision> teamColourDecisions) {
	}
}
