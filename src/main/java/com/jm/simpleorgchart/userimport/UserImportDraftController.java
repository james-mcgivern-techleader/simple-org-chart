package com.jm.simpleorgchart.userimport;

import java.io.IOException;
import java.net.URI;
import java.util.Collection;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import jakarta.servlet.ServletException;
import jakarta.servlet.http.Part;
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
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.multipart.MultipartHttpServletRequest;

import com.jm.simpleorgchart.auth.LocalOidcUser;

@RestController
@RequestMapping(value = "/api/user-import-drafts", produces = MediaType.APPLICATION_JSON_VALUE)
public class UserImportDraftController {

	private static final String ADMIN_AUTHORIZATION =
			"@localUserAuthorization.hasRole(authentication, T(com.jm.simpleorgchart.user.UserRole).ADMIN)";
	private static final Map<String, Long> REQUIRED_PARTS = Map.of("file", 1L, "settings", 1L);

	private final UserImportDraftService service;
	private final UserImportDraftResponseFactory responseFactory;

	public UserImportDraftController(UserImportDraftService service, UserImportDraftResponseFactory responseFactory) {
		this.service = service;
		this.responseFactory = responseFactory;
	}

	@PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
	@PreAuthorize(ADMIN_AUTHORIZATION)
	public ResponseEntity<UserImportDraftResponse> create(
			Authentication authentication,
			MultipartHttpServletRequest servletRequest,
			@RequestPart("file") MultipartFile file,
			@Valid @RequestPart("settings") CreateRequest settings) throws IOException {
		requireExactParts(servletRequest);
		UserImportDraftResponse response = responseFactory.create(service.create(
				localUserId(authentication), file.getBytes(), settings.firstRow(), settings.inheritFrom()));
		return ResponseEntity.created(URI.create("/api/user-import-drafts/" + response.id()))
				.eTag(response.etag()).body(response);
	}

	@GetMapping("/{draftId}")
	@PreAuthorize(ADMIN_AUTHORIZATION)
	public ResponseEntity<UserImportDraftResponse> get(
			Authentication authentication,
			@PathVariable UUID draftId,
			WebRequest request) {
		UserImportDraftResponse response = responseFactory.create(service.get(localUserId(authentication), draftId));
		if (request.checkNotModified(response.etag())) {
			return ResponseEntity.status(HttpStatus.NOT_MODIFIED).eTag(response.etag()).build();
		}
		return ResponseEntity.ok().eTag(response.etag()).body(response);
	}

	@PutMapping(value = "/{draftId}/settings", consumes = MediaType.APPLICATION_JSON_VALUE)
	@PreAuthorize(ADMIN_AUTHORIZATION)
	public ResponseEntity<UserImportDraftResponse> updateSettings(
			Authentication authentication,
			@PathVariable UUID draftId,
			@RequestHeader(value = HttpHeaders.IF_MATCH, required = false) String ifMatch,
			@Valid @RequestBody UserImportDraftSettingsRequest settings) {
		if (ifMatch == null) {
			throw new UserImportIfMatchRequiredException();
		}
		UserImportDraftEtag parsedIfMatch = UserImportDraftEtag.parse(ifMatch);
		UserImportDraftResponse response = responseFactory.create(service.updateSettings(
				localUserId(authentication), draftId, parsedIfMatch, settings.toSettings()));
		return ResponseEntity.ok().eTag(response.etag()).body(response);
	}

	private static void requireExactParts(MultipartHttpServletRequest request) {
		Collection<Part> parts;
		try {
			parts = request.getParts();
		} catch (IOException | ServletException exception) {
			throw new IllegalArgumentException("Multipart request is invalid", exception);
		}
		Map<String, Long> counts = parts.isEmpty()
				? partCounts(request)
				: parts.stream().map(Part::getName)
						.collect(Collectors.groupingBy(Function.identity(), Collectors.counting()));
		if (!counts.equals(REQUIRED_PARTS)) {
			throw new IllegalArgumentException("Multipart request must contain exactly one file and one settings part");
		}
	}

	private static Map<String, Long> partCounts(MultipartHttpServletRequest request) {
		return request.getMultiFileMap().entrySet().stream().collect(Collectors.toMap(
				Map.Entry::getKey, entry -> (long) entry.getValue().size()));
	}

	private static UUID localUserId(Authentication authentication) {
		return ((LocalOidcUser) authentication.getPrincipal()).localUserId();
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
