package com.jm.simpleorgchart.orgimport;

import java.io.IOException;
import java.util.Locale;
import java.util.UUID;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.security.core.Authentication;
import org.springframework.web.multipart.MultipartHttpServletRequest;
import org.springframework.web.util.WebUtils;
import com.jm.simpleorgchart.auth.LocalOidcUser;

final class OrganisationImportRequestBoundary {
	static final String ADMIN = "@localUserAuthorization.hasRole(authentication, T(com.jm.simpleorgchart.user.UserRole).ADMIN)";
	private OrganisationImportRequestBoundary() { }
	static UUID actor(Authentication authentication) { return ((LocalOidcUser) authentication.getPrincipal()).localUserId(); }
	static UUID id(String value) {
		if (!value.matches("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}")) throw new IllegalArgumentException("A canonical UUID is required");
		return UUID.fromString(value);
	}
	static String requireIfMatch(String value) {
		if (value == null) throw new OrganisationImportIfMatchRequiredException();
		return value;
	}
	static void requireEmpty(HttpServletRequest request) throws IOException, ServletException {
		boolean nonempty = request.getContentLengthLong() > 0 || request.getInputStream().read() != -1;
		if (!nonempty && request.getContentType() != null && request.getContentType().toLowerCase(Locale.ROOT).startsWith("multipart/")) {
			var multipart = WebUtils.getNativeRequest(request, MultipartHttpServletRequest.class);
			nonempty = (multipart != null && !multipart.getMultiFileMap().isEmpty()) || !request.getParts().isEmpty();
		}
		if (nonempty) throw new IllegalArgumentException("Organisation import transition request body must be empty");
	}
}
