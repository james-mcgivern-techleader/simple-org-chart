package com.jm.simpleorgchart.importworkflow;

import java.io.IOException;
import java.util.Collection;
import java.util.Collections;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.Part;

import org.springframework.security.core.Authentication;
import org.springframework.web.multipart.MultipartHttpServletRequest;
import org.springframework.web.util.WebUtils;

import com.jm.simpleorgchart.auth.LocalOidcUser;

public final class ImportRequestBoundary {

	private static final Map<String, Long> UPLOAD_PARTS = Map.of("file", 1L, "settings", 1L);

	private ImportRequestBoundary() {
	}

	public static UUID actor(Authentication authentication) {
		return ((LocalOidcUser) authentication.getPrincipal()).localUserId();
	}

	public static UUID canonicalId(String value) {
		return CanonicalUuid.parse(value, "Import resource ID");
	}

	public static StrongEtag ifMatch(HttpServletRequest request, ImportType importType) {
		String value = singleHeader(request, "If-Match", false);
		if (value == null) {
			throw ImportProtocolException.of(importType, ImportProtocolFailure.IF_MATCH_REQUIRED);
		}
		return StrongEtag.parse(value);
	}

	public static ImportIdempotencyKey idempotencyKey(HttpServletRequest request) {
		return ImportIdempotencyKey.parse(singleHeader(request, "Idempotency-Key", true));
	}

	public static String singleHeader(HttpServletRequest request, String name, boolean required) {
		var values = Collections.list(request.getHeaders(name));
		if (values.isEmpty()) {
			if (required) {
				throw new IllegalArgumentException("Exactly one " + name + " header is required");
			}
			return null;
		}
		if (values.size() != 1) {
			throw new IllegalArgumentException("Exactly one " + name + " header is required");
		}
		return values.getFirst();
	}

	public static void requireUpload(MultipartHttpServletRequest request) {
		Collection<Part> parts;
		try {
			parts = request.getParts();
		}
		catch (IOException | ServletException exception) {
			throw new IllegalArgumentException("Multipart request is invalid", exception);
		}
		Map<String, Long> counts = parts.isEmpty()
				? request.getMultiFileMap().entrySet().stream().collect(Collectors.toMap(
						Map.Entry::getKey, entry -> (long) entry.getValue().size()))
				: parts.stream().map(Part::getName)
						.collect(Collectors.groupingBy(Function.identity(), Collectors.counting()));
		if (!counts.equals(UPLOAD_PARTS)) {
			throw new IllegalArgumentException("Multipart request must contain exactly one file and one settings part");
		}
	}

	public static void requireEmpty(HttpServletRequest request) throws IOException, ServletException {
		boolean nonempty = request.getContentLengthLong() > 0 || request.getInputStream().read() != -1;
		MultipartHttpServletRequest multipart = WebUtils.getNativeRequest(request, MultipartHttpServletRequest.class);
		if (multipart != null) {
			nonempty = nonempty || !multipart.getMultiFileMap().isEmpty() || !request.getParts().isEmpty();
		}
		if (nonempty) {
			throw new IllegalArgumentException("Import transition request body must be empty");
		}
	}
}
