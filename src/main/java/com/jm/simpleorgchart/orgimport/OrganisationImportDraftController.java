package com.jm.simpleorgchart.orgimport;

import java.io.IOException;
import java.net.URI;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import jakarta.servlet.ServletException;
import jakarta.servlet.http.Part;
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
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.multipart.MultipartHttpServletRequest;

import com.jm.simpleorgchart.auth.LocalOidcUser;

@RestController
@RequestMapping(value = "/api/organisation-import-drafts", produces = MediaType.APPLICATION_JSON_VALUE)
public class OrganisationImportDraftController {

	private static final String ADMIN_AUTHORIZATION =
			"@localUserAuthorization.hasRole(authentication, T(com.jm.simpleorgchart.user.UserRole).ADMIN)";
	private static final Map<String, Long> REQUIRED_PARTS = Map.of("file", 1L, "settings", 1L);

	private final OrganisationImportDraftService service;
	private final OrganisationImportDraftResponseFactory responseFactory;

	public OrganisationImportDraftController(
			OrganisationImportDraftService service,
			OrganisationImportDraftResponseFactory responseFactory) {
		this.service = service;
		this.responseFactory = responseFactory;
	}

	@PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
	@PreAuthorize(ADMIN_AUTHORIZATION)
	public ResponseEntity<OrganisationImportDraftResponse> create(
			Authentication authentication,
			MultipartHttpServletRequest servletRequest,
			@RequestPart("file") MultipartFile file,
			@Valid @RequestPart("settings") CreateRequest settings) throws IOException {
		requireExactParts(servletRequest);
		OrganisationImportDraftResponse response = responseFactory.create(service.create(
				localUserId(authentication), file.getBytes(), settings.existingEmailStrategy()));
		return ResponseEntity.created(URI.create("/api/organisation-import-drafts/" + response.id()))
				.eTag(response.etag()).body(response);
	}

	@GetMapping("/{draftId}")
	@PreAuthorize(ADMIN_AUTHORIZATION)
	public ResponseEntity<OrganisationImportDraftResponse> get(
			Authentication authentication,
			@PathVariable String draftId,
			WebRequest request) {
		OrganisationImportDraftResponse response = responseFactory.create(
				service.get(localUserId(authentication), canonicalId(draftId)));
		if (request.checkNotModified(response.etag())) {
			return ResponseEntity.status(HttpStatus.NOT_MODIFIED).eTag(response.etag()).build();
		}
		return ResponseEntity.ok().eTag(response.etag()).body(response);
	}

	@PutMapping(value = "/{draftId}/resolutions", consumes = MediaType.APPLICATION_JSON_VALUE)
	@PreAuthorize(ADMIN_AUTHORIZATION)
	public ResponseEntity<OrganisationImportDraftResponse> updateResolutions(
			Authentication authentication,
			@PathVariable String draftId,
			@RequestHeader(value = HttpHeaders.IF_MATCH, required = false) String ifMatch,
			@Valid @RequestBody ResolutionsRequest settings) {
		if (ifMatch == null) {
			throw new OrganisationImportIfMatchRequiredException();
		}
		OrganisationImportDraftEtag parsedIfMatch = OrganisationImportDraftEtag.parse(ifMatch);
		OrganisationImportDraftResponse response = responseFactory.create(service.updateResolutions(
				localUserId(authentication), canonicalId(draftId), parsedIfMatch,
				settings.existingEmailStrategy(), settings.teamColourDecisions()));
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

	private static UUID canonicalId(String value) {
		if (!value.matches("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}")) {
			throw new IllegalArgumentException("A canonical UUID is required");
		}
		return UUID.fromString(value);
	}

	public record CreateRequest(@NotNull OrganisationExistingEmailStrategy existingEmailStrategy) { }

	public record ResolutionsRequest(
			@NotNull OrganisationExistingEmailStrategy existingEmailStrategy,
			@NotNull @Size(max = 1000) List<@NotNull TeamColourDecision> teamColourDecisions) { }
}
