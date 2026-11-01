package com.jm.simpleorgchart.userimport;

import java.util.Optional;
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
	private final UserImportDraftResponseFactory responseFactory;

	public UserImportWorkflowController(
			UserImportDraftService draftService,
			UserImportDraftResponseFactory responseFactory) {
		this.draftService = draftService;
		this.responseFactory = responseFactory;
	}

	@GetMapping
	@PreAuthorize(ADMIN_AUTHORIZATION)
	public ResponseEntity<UserImportWorkflowResponse> get(Authentication authentication) {
		UUID actorId = ((LocalOidcUser) authentication.getPrincipal()).localUserId();
		Optional<UserImportDraftView> draft = draftService.currentDraft(actorId);
		if (draft.isEmpty()) {
			return ResponseEntity.noContent().build();
		}
		UserImportDraftResponse response = responseFactory.create(draft.orElseThrow());
		return ResponseEntity.ok(new UserImportWorkflowResponse(UserImportWorkflowResponse.Kind.DRAFT, response));
	}
}
