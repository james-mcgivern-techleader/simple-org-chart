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

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.enums.ParameterIn;
import io.swagger.v3.oas.annotations.headers.Header;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Encoding;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;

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
	@Operation(operationId = "createUserImportDraft")
	@ApiResponse(responseCode = "201", description = "Successful response",
			content = @Content(mediaType = "application/json",
					schema = @Schema(ref = "#/components/schemas/UserImportWorkflowResponse")),
			headers = @Header(name = "ETag",
					schema = @Schema(ref = "#/components/schemas/StrongEtag")))
	@io.swagger.v3.oas.annotations.parameters.RequestBody(required = true,
			content = @Content(mediaType = "multipart/form-data",
					encoding = @Encoding(name = "settings", contentType = "application/json")))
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
	@Operation(operationId = "getUserImportDraft")
	@ApiResponse(responseCode = "200", description = "Successful response",
			content = @Content(mediaType = "application/json",
					schema = @Schema(ref = "#/components/schemas/UserImportWorkflowResponse")),
			headers = @Header(name = "ETag",
					schema = @Schema(ref = "#/components/schemas/StrongEtag")))
	@ApiResponse(responseCode = "304", description = "Not modified",
			content = @Content,
			headers = @Header(name = "ETag",
					schema = @Schema(ref = "#/components/schemas/StrongEtag")))
	@Parameter(name = "If-None-Match", in = ParameterIn.HEADER, schema = @Schema(type = "string"))
	public ResponseEntity<ImportWorkflowResponse<UserImportDraftResponse, UserImportPreviewResponse>> get(
			Authentication authentication,
			@Parameter(schema = @Schema(type = "string", format = "uuid")) @PathVariable String draftId,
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
	@Operation(operationId = "updateUserImportDraft")
	@ApiResponse(responseCode = "200", description = "Successful response",
			content = @Content(mediaType = "application/json",
					schema = @Schema(ref = "#/components/schemas/UserImportWorkflowResponse")),
			headers = @Header(name = "ETag",
					schema = @Schema(ref = "#/components/schemas/StrongEtag")))
	@Parameter(name = "If-Match", in = ParameterIn.HEADER, required = true, schema = @Schema(ref = "#/components/schemas/StrongEtag"))
	public ResponseEntity<ImportWorkflowResponse<UserImportDraftResponse, UserImportPreviewResponse>> updateSettings(
			Authentication authentication,
			@Parameter(schema = @Schema(type = "string", format = "uuid")) @PathVariable String draftId,
			@Valid @RequestBody UserImportDraftSettingsRequest settings,
			HttpServletRequest request) {
		UUID id = ImportRequestBoundary.canonicalId(draftId);
		UserImportDraftEtag ifMatch = UserImportDraftEtag.parse(
				ImportRequestBoundary.ifMatch(request, ImportType.USERS).value());
		UserImportDraftResponse response = responseFactory.create(service.updateSettings(
				ImportRequestBoundary.actor(authentication), id, ifMatch, settings.toSettings()));
		return ResponseEntity.ok().eTag(response.etag()).body(ImportWorkflowResponse.draft(response));
	}

	@Schema(name = "UserImportDraftCreateRequest")
	public record CreateRequest(
			@Schema(requiredMode = Schema.RequiredMode.REQUIRED) @NotNull FirstRow firstRow,
			@Schema(requiredMode = Schema.RequiredMode.NOT_REQUIRED, nullable = true) UUID inheritFromDraftId,
			@Schema(requiredMode = Schema.RequiredMode.NOT_REQUIRED, nullable = true) UUID inheritFromPreviewId) {

		Optional<UUID> inheritFrom() {
			if (inheritFromDraftId != null && inheritFromPreviewId != null) {
				throw new IllegalArgumentException("Only one inherited workflow ID may be supplied");
			}
			return Optional.ofNullable(inheritFromDraftId != null ? inheritFromDraftId : inheritFromPreviewId);
		}
	}
}
