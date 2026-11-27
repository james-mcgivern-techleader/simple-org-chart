package com.jm.simpleorgchart.userimport;

import java.io.IOException;
import java.net.URI;
import java.util.Optional;
import java.util.UUID;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;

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
@RequestMapping(value = "/api/imports/users/drafts", produces = MediaType.APPLICATION_JSON_VALUE)
public class UserImportDraftController {

	private static final String ADMIN_AUTHORIZATION =
			"@localUserAuthorization.hasRole(authentication, T(com.jm.simpleorgchart.user.UserRole).ADMIN)";
	private final UserImportDraftService service;
	private final UserImportDraftResponseFactory responseFactory;

	public UserImportDraftController(UserImportDraftService service, UserImportDraftResponseFactory responseFactory) {
		this.service = service;
		this.responseFactory = responseFactory;
	}

	@PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
	@PreAuthorize(ADMIN_AUTHORIZATION)
	public ResponseEntity<ImportWorkflowResponse<UserImportDraftResponse, UserImportPreviewResponse>> create(
			Authentication authentication,
			MultipartHttpServletRequest servletRequest,
			@RequestPart("file") MultipartFile file,
			@Valid @RequestPart("settings") CreateRequest settings) throws IOException {
		ImportRequestBoundary.requireUpload(servletRequest);
		UserImportDraftResponse response = responseFactory.create(service.create(
				ImportRequestBoundary.actor(authentication), file.getBytes(), settings.firstRow(), settings.inheritFrom()));
		return ResponseEntity.created(URI.create("/api/imports/users/drafts/" + response.id()))
				.header(HttpHeaders.ETAG, response.etag())
				.body(ImportWorkflowResponse.draft(response));
	}

	@GetMapping("/{draftId}")
	@PreAuthorize(ADMIN_AUTHORIZATION)
	public ResponseEntity<ImportWorkflowResponse<UserImportDraftResponse, UserImportPreviewResponse>> get(
			Authentication authentication,
			@PathVariable String draftId,
			WebRequest request) {
		UserImportDraftResponse response = responseFactory.create(service.get(
				ImportRequestBoundary.actor(authentication), ImportRequestBoundary.canonicalId(draftId)));
		if (request.checkNotModified(response.etag())) {
			return ResponseEntity.status(HttpStatus.NOT_MODIFIED).eTag(response.etag()).build();
		}
		return ResponseEntity.ok().eTag(response.etag()).body(ImportWorkflowResponse.draft(response));
	}

	@PutMapping(value = "/{draftId}", consumes = MediaType.APPLICATION_JSON_VALUE)
	@PreAuthorize(ADMIN_AUTHORIZATION)
	public ResponseEntity<ImportWorkflowResponse<UserImportDraftResponse, UserImportPreviewResponse>> updateSettings(
			Authentication authentication,
			@PathVariable String draftId,
			@Valid @RequestBody UserImportDraftSettingsRequest settings,
			HttpServletRequest request) {
		UUID id = ImportRequestBoundary.canonicalId(draftId);
		UserImportDraftEtag ifMatch = UserImportDraftEtag.parse(
				ImportRequestBoundary.ifMatch(request, ImportType.USERS).value());
		UserImportDraftResponse response = responseFactory.create(service.updateSettings(
				ImportRequestBoundary.actor(authentication), id, ifMatch, settings.toSettings()));
		return ResponseEntity.ok().eTag(response.etag()).body(ImportWorkflowResponse.draft(response));
	}

	public record CreateRequest(
			@NotNull FirstRow firstRow,
			UUID inheritFromDraftId,
			UUID inheritFromPreviewId) {

		Optional<UUID> inheritFrom() {
			if (inheritFromDraftId != null && inheritFromPreviewId != null) {
				throw new IllegalArgumentException("Only one inherited workflow ID may be supplied");
			}
			return Optional.ofNullable(inheritFromDraftId != null ? inheritFromDraftId : inheritFromPreviewId);
		}
	}
}
