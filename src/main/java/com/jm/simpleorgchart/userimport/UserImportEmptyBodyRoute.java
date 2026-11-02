package com.jm.simpleorgchart.userimport;

import jakarta.servlet.http.HttpServletRequest;

import org.springframework.http.HttpMethod;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;

enum UserImportEmptyBodyRoute {
	CONFIRMATION(
			"/api/user-import-previews/{previewId}/confirmation",
			"User import confirmation request body must be empty",
			true),
	DRAFT_PREVIEW(
			"/api/user-import-drafts/{draftId}/previews",
			"User import draft preview request body must be empty",
			false),
	PREVIEW_DRAFT(
			"/api/user-import-previews/{previewId}/drafts",
			"User import preview draft request body must be empty",
			false);

	private final PathPatternRequestMatcher matcher;
	private final String invalidBodyMessage;
	private final boolean audited;

	UserImportEmptyBodyRoute(String path, String invalidBodyMessage, boolean audited) {
		this.matcher = PathPatternRequestMatcher.pathPattern(HttpMethod.POST, path);
		this.invalidBodyMessage = invalidBodyMessage;
		this.audited = audited;
	}

	static UserImportEmptyBodyRoute match(HttpServletRequest request) {
		for (UserImportEmptyBodyRoute route : values()) {
			if (route.matcher.matches(request)) {
				return route;
			}
		}
		return null;
	}

	String invalidBodyMessage() {
		return invalidBodyMessage;
	}

	boolean audited() {
		return audited;
	}
}
