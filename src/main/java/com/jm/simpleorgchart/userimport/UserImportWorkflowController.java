package com.jm.simpleorgchart.userimport;

import java.util.UUID;

import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.jm.simpleorgchart.auth.LocalOidcUser;

@RestController
@RequestMapping(value = "/api/user-import-workflow", produces = MediaType.APPLICATION_JSON_VALUE)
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
	public ResponseEntity<UserImportWorkflowResponse> get(Authentication authentication) {
		UUID actorId = ((LocalOidcUser) authentication.getPrincipal()).localUserId();
		StoredUserImportWorkflow workflow = draftService.currentWorkflow(actorId).orElse(null);
		if (workflow == null) {
			return ResponseEntity.noContent().build();
		}
		UserImportWorkflowResponse response = switch (workflow) {
			case StoredUserImportDraft draft -> UserImportWorkflowResponse.draft(
					draftResponseFactory.create(draftService.view(draft)));
			case StoredUserImportPreview preview -> {
				Long currentRevision = preview.capturedOrganisationRevision() == null
						? null
						: snapshotReader.currentRevision();
				yield UserImportWorkflowResponse.preview(previewResponseFactory.create(
						new UserImportPreviewView(preview, currentRevision)));
			}
		};
		return ResponseEntity.ok(response);
	}
}
