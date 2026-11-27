package com.jm.simpleorgchart.userimport;

import java.util.UUID;

import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.jm.simpleorgchart.auth.LocalOidcUser;
import com.jm.simpleorgchart.importworkflow.ImportWorkflowResponse;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.headers.Header;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;

@RestController
@RequestMapping(value = "/api/imports/users/workflow", produces = MediaType.APPLICATION_JSON_VALUE)
public class UserImportWorkflowController {

	private static final String ADMIN_AUTHORIZATION =
			"@localUserAuthorization.hasRole(authentication, T(com.jm.simpleorgchart.user.UserRole).ADMIN)";

	private final UserImportDraftService draftService;
	private final UserImportDraftResponseFactory draftResponseFactory;
	private final UserImportPreviewResponseFactory previewResponseFactory;
	private final UserImportSnapshotReader snapshotReader;

	public UserImportWorkflowController(
			UserImportDraftService draftService,
			UserImportDraftResponseFactory draftResponseFactory,
			UserImportPreviewResponseFactory previewResponseFactory,
			UserImportSnapshotReader snapshotReader) {
		this.draftService = draftService;
		this.draftResponseFactory = draftResponseFactory;
		this.previewResponseFactory = previewResponseFactory;
		this.snapshotReader = snapshotReader;
	}

	@GetMapping
	@PreAuthorize(ADMIN_AUTHORIZATION)
	@Operation(operationId = "getUserImportWorkflow")
	@ApiResponse(responseCode = "200", description = "Successful response",
			content = @Content(mediaType = "application/json",
					schema = @Schema(ref = "#/components/schemas/UserImportWorkflowResponse")),
			headers = @Header(name = "ETag",
					schema = @Schema(ref = "#/components/schemas/StrongEtag")))
	public ResponseEntity<ImportWorkflowResponse<UserImportDraftResponse, UserImportPreviewResponse>> get(
			Authentication authentication) {
		UUID actorId = ((LocalOidcUser) authentication.getPrincipal()).localUserId();
		StoredUserImportWorkflow workflow = draftService.currentWorkflow(actorId).orElse(null);
		if (workflow == null) {
			return ResponseEntity.ok(ImportWorkflowResponse.empty());
		}
		if (workflow instanceof StoredUserImportDraft draft) {
			UserImportDraftResponse response = draftResponseFactory.create(draftService.view(draft));
			return ResponseEntity.ok().header(HttpHeaders.ETAG, response.etag())
					.body(ImportWorkflowResponse.draft(response));
		}
		StoredUserImportPreview preview = (StoredUserImportPreview) workflow;
		UserImportPreviewResponse response = previewResponseFactory.create(
				new UserImportPreviewView(preview, snapshotReader.currentRevision()));
		return ResponseEntity.ok().header(HttpHeaders.ETAG, response.etag())
				.body(ImportWorkflowResponse.preview(response));
	}
}
