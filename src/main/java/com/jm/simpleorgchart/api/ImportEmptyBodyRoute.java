package com.jm.simpleorgchart.api;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpMethod;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;

/** Shared routing only; each workflow owns its body validation and confirmation audit. */
public enum ImportEmptyBodyRoute {
	USER_CONFIRMATION(Owner.USER, "/api/user-import-previews/{previewId}/confirmation", "User import confirmation request body must be empty", true),
	USER_DRAFT_PREVIEW(Owner.USER, "/api/user-import-drafts/{draftId}/previews", "User import draft preview request body must be empty", false),
	USER_PREVIEW_DRAFT(Owner.USER, "/api/user-import-previews/{previewId}/drafts", "User import preview draft request body must be empty", false),
	ORGANISATION_CONFIRMATION(Owner.ORGANISATION, "/api/organisation-import-previews/{previewId}/confirmation", "Organisation import confirmation request body must be empty", true),
	ORGANISATION_DRAFT_PREVIEW(Owner.ORGANISATION, "/api/organisation-import-drafts/{draftId}/previews", "Organisation import draft preview request body must be empty", false),
	ORGANISATION_PREVIEW_DRAFT(Owner.ORGANISATION, "/api/organisation-import-previews/{previewId}/drafts", "Organisation import preview draft request body must be empty", false),
	ORGANISATION_REVALIDATION(Owner.ORGANISATION, "/api/organisation-import-previews/{previewId}/revalidations", "Organisation import revalidation request body must be empty", false);

	public enum Owner { USER, ORGANISATION }
	private final Owner owner;
	private final PathPatternRequestMatcher matcher;
	private final String invalidBodyMessage;
	private final boolean confirmation;

	ImportEmptyBodyRoute(Owner owner, String path, String invalidBodyMessage, boolean confirmation) {
		this.owner = owner;
		this.matcher = PathPatternRequestMatcher.pathPattern(HttpMethod.POST, path);
		this.invalidBodyMessage = invalidBodyMessage;
		this.confirmation = confirmation;
	}
	public static ImportEmptyBodyRoute match(HttpServletRequest request) {
		for (var route : values()) if (route.matcher.matches(request)) return route;
		return null;
	}
	public Owner owner() { return owner; }
	public String invalidBodyMessage() { return invalidBodyMessage; }
	public boolean confirmation() { return confirmation; }
}
