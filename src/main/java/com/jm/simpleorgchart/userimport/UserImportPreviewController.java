package com.jm.simpleorgchart.userimport;

import com.jm.simpleorgchart.importworkflow.StrongEtag;
import com.jm.simpleorgchart.importworkflow.ImportIdempotencyKey;

import java.io.IOException;
import java.net.URI;
import java.util.UUID;

import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;

import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.context.request.WebRequest;

import com.jm.simpleorgchart.auth.LocalOidcUser;

@RestController
@RequestMapping(value = "/api/user-import-previews", produces = MediaType.APPLICATION_JSON_VALUE)
public class UserImportPreviewController {

	private static final String ADMIN_AUTHORIZATION =
			"@localUserAuthorization.hasRole(authentication, T(com.jm.simpleorgchart.user.UserRole).ADMIN)";
	private final UserImportPreviewService service;
	private final UserImportPreviewResponseFactory responseFactory;
	private final UserImportConfirmationService confirmationService;

	public UserImportPreviewController(
			UserImportPreviewService service,
			UserImportPreviewResponseFactory responseFactory,
			UserImportConfirmationService confirmationService) {
		this.service = service;
		this.responseFactory = responseFactory;
		this.confirmationService = confirmationService;
	}

	@GetMapping("/{previewId}")
	@PreAuthorize(ADMIN_AUTHORIZATION)
	public ResponseEntity<UserImportPreviewResponse> get(
			Authentication authentication,
			@PathVariable UUID previewId,
			WebRequest request) {
		UserImportPreviewResponse response = responseFactory.create(
				service.get(localUserId(authentication), previewId));
		if (request.checkNotModified(response.etag())) {
			return ResponseEntity.status(HttpStatus.NOT_MODIFIED).eTag(response.etag()).build();
		}
		return ResponseEntity.ok().eTag(response.etag()).body(response);
	}

	@PostMapping("/{previewId}/revalidations")
	@PreAuthorize(ADMIN_AUTHORIZATION)
	public ResponseEntity<UserImportPreviewResponse> revalidate(
			Authentication authentication,
			@PathVariable UUID previewId) {
		UserImportPreviewView view = service.revalidate(localUserId(authentication), previewId);
		return created(responseFactory.create(view));
	}

	@PostMapping("/{previewId}/confirmation")
	@PreAuthorize(ADMIN_AUTHORIZATION)
	public ResponseEntity<UserImportConfirmationResponse> confirm(
			Authentication authentication,
			@PathVariable String previewId,
			@RequestHeader(value = HttpHeaders.IF_MATCH, required = false) String ifMatch,
			@RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey,
			HttpServletRequest request) throws IOException, ServletException {
		UUID parsedPreviewId = parseCanonicalPreviewId(previewId);
		if (ifMatch == null) {
			throw new UserImportIfMatchRequiredException();
		}
		StrongEtag parsedIfMatch = StrongEtag.parse(ifMatch);
		ImportIdempotencyKey parsedKey = ImportIdempotencyKey.parse(idempotencyKey);
		UserImportEmptyBodyRequest.requireEmpty(
				request, "User import confirmation request body must be empty");
		UserImportConfirmationAudit.markServiceInvoked(request);
		UserImportConfirmationResult result = confirmationService.confirm(
				localUserId(authentication), parsedPreviewId, parsedKey, parsedIfMatch);
		return ResponseEntity.ok(UserImportConfirmationResponse.from(result));
	}

	private static ResponseEntity<UserImportPreviewResponse> created(UserImportPreviewResponse response) {
		URI location = URI.create("/api/user-import-previews/" + response.id());
		return ResponseEntity.created(location)
				.header(HttpHeaders.ETAG, response.etag())
				.body(response);
	}

	private static UUID parseCanonicalPreviewId(String value) {
		if (value == null || value.length() != 36) {
			throw new IllegalArgumentException("Preview ID must be a canonical UUID");
		}
		UUID parsed;
		try {
			parsed = UUID.fromString(value);
		} catch (IllegalArgumentException exception) {
			throw new IllegalArgumentException("Preview ID must be a canonical UUID");
		}
		if (!parsed.toString().equals(value)) {
			throw new IllegalArgumentException("Preview ID must be a canonical UUID");
		}
		return parsed;
	}

	private static UUID localUserId(Authentication authentication) {
		return ((LocalOidcUser) authentication.getPrincipal()).localUserId();
	}
}
