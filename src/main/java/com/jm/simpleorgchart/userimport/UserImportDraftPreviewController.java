package com.jm.simpleorgchart.userimport;

import java.io.IOException;
import java.net.URI;
import java.util.UUID;

import jakarta.servlet.http.HttpServletRequest;

import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.jm.simpleorgchart.auth.LocalOidcUser;

@RestController
@RequestMapping(value = "/api/user-import-drafts", produces = MediaType.APPLICATION_JSON_VALUE)
public class UserImportDraftPreviewController {

	private static final String ADMIN_AUTHORIZATION =
			"@localUserAuthorization.hasRole(authentication, T(com.jm.simpleorgchart.user.UserRole).ADMIN)";

	private final UserImportDraftPreviewService service;
	private final UserImportDraftResponseFactory draftResponseFactory;
	private final UserImportPreviewResponseFactory previewResponseFactory;

	public UserImportDraftPreviewController(
			UserImportDraftPreviewService service,
			UserImportDraftResponseFactory draftResponseFactory,
			UserImportPreviewResponseFactory previewResponseFactory) {
		this.service = service;
		this.draftResponseFactory = draftResponseFactory;
		this.previewResponseFactory = previewResponseFactory;
	}

	@PostMapping("/{draftId}/previews")
	@PreAuthorize(ADMIN_AUTHORIZATION)
	public ResponseEntity<?> generate(
			Authentication authentication,
			@PathVariable UUID draftId,
			@RequestHeader(value = HttpHeaders.IF_MATCH, required = false) String ifMatch,
			HttpServletRequest request) throws IOException {
		if (ifMatch == null) {
			throw new UserImportIfMatchRequiredException();
		}
		UserImportDraftEtag parsedIfMatch = UserImportDraftEtag.parse(ifMatch);
		requireEmptyBody(request);
		return switch (service.generate(localUserId(authentication), draftId, parsedIfMatch)) {
			case UserImportDraftPreviewResult.Created created -> created(created.preview());
			case UserImportDraftPreviewResult.MappingRejected rejected -> rejected(rejected.draft());
		};
	}

	private ResponseEntity<UserImportPreviewResponse> created(UserImportPreviewView view) {
		UserImportPreviewResponse response = previewResponseFactory.create(view);
		return ResponseEntity.created(URI.create("/api/user-import-previews/" + response.id()))
				.header(HttpHeaders.ETAG, response.etag())
				.body(response);
	}

	private ResponseEntity<UserImportDraftResponse> rejected(UserImportDraftView view) {
		UserImportDraftResponse response = draftResponseFactory.create(view);
		return ResponseEntity.status(HttpStatus.UNPROCESSABLE_CONTENT)
				.header(HttpHeaders.ETAG, response.etag())
				.body(response);
	}

	private static void requireEmptyBody(HttpServletRequest request) throws IOException {
		if (request.getInputStream().read() != -1) {
			throw new IllegalArgumentException("User import draft preview request body must be empty");
		}
	}

	private static UUID localUserId(Authentication authentication) {
		return ((LocalOidcUser) authentication.getPrincipal()).localUserId();
	}
}
