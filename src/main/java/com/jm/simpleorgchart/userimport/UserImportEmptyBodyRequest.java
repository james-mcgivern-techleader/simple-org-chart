package com.jm.simpleorgchart.userimport;

import java.io.IOException;
import java.util.Locale;

import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;

import org.springframework.web.multipart.MultipartHttpServletRequest;
import org.springframework.web.util.WebUtils;

final class UserImportEmptyBodyRequest {

	private UserImportEmptyBodyRequest() {
	}

	static void requireEmpty(HttpServletRequest request, String message) throws IOException, ServletException {
		if (hasNonEmptyBody(request)) {
			throw new IllegalArgumentException(message);
		}
	}

	static boolean hasNonEmptyBody(HttpServletRequest request) throws IOException, ServletException {
		if (request.getContentLengthLong() > 0 || request.getInputStream().read() != -1) {
			return true;
		}
		if (request.getContentType() == null
				|| !request.getContentType().toLowerCase(Locale.ROOT).startsWith("multipart/")) {
			return false;
		}
		MultipartHttpServletRequest multipartRequest =
				WebUtils.getNativeRequest(request, MultipartHttpServletRequest.class);
		return (multipartRequest != null && !multipartRequest.getMultiFileMap().isEmpty())
				|| !request.getParts().isEmpty();
	}
}
