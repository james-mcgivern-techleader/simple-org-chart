package com.jm.simpleorgchart.userimport;

import java.io.IOException;
import java.net.URI;
import java.util.UUID;

import jakarta.servlet.http.HttpServletRequest;

import org.springframework.http.HttpHeaders;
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
@RequestMapping(value = "/api/user-import-previews", produces = MediaType.APPLICATION_JSON_VALUE)
public class UserImportPreviewDraftController {

	private static final String ADMIN_AUTHORIZATION =
			"@localUserAuthorization.hasRole(authentication, T(com.jm.simpleorgchart.user.UserRole).ADMIN)";

	private final UserImportPreviewDraftService service;
	private final UserImportDraftResponseFactory responseFactory;

	public UserImportPreviewDraftController(
			UserImportPreviewDraftService service,
			UserImportDraftResponseFactory responseFactory) {
		this.service = service;
		this.responseFactory = responseFactory;
	}

	@PostMapping("/{previewId}/drafts")
	@PreAuthorize(ADMIN_AUTHORIZATION)
	public ResponseEntity<UserImportDraftResponse> create(
			Authentication authentication,
			@PathVariable UUID previewId,
			@RequestHeader(value = HttpHeaders.IF_MATCH, required = false) String ifMatch,
			HttpServletRequest request) throws IOException {
		if (ifMatch == null) {
			throw new UserImportIfMatchRequiredException();
		}
		UserImportStrongEtag parsedIfMatch = UserImportStrongEtag.parse(ifMatch);
		requireEmptyBody(request);
		UUID actorId = ((LocalOidcUser) authentication.getPrincipal()).localUserId();
		UserImportDraftResponse response = responseFactory.create(
				service.resume(actorId, previewId, parsedIfMatch));
		return ResponseEntity.created(URI.create("/api/user-import-drafts/" + response.id()))
				.eTag(response.etag())
				.body(response);
	}

	private static void requireEmptyBody(HttpServletRequest request) throws IOException {
		if (request.getInputStream().read() != -1) {
			throw new IllegalArgumentException("User import preview draft request body must be empty");
		}
	}
}
