package com.jm.simpleorgchart.importworkflow;

import jakarta.servlet.http.HttpServletRequest;

import java.util.Map;

import org.springframework.http.HttpMethod;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;

public enum ImportRoute {
	USER_WORKFLOW(HttpMethod.GET, "/api/imports/users/workflow", ImportType.USERS, Operation.WORKFLOW),
	USER_DRAFT_CREATE(HttpMethod.POST, "/api/imports/users/drafts", ImportType.USERS, Operation.DRAFT_CREATE),
	USER_DRAFT_READ(HttpMethod.GET, "/api/imports/users/drafts/{draftId}", ImportType.USERS, Operation.DRAFT_READ),
	USER_DRAFT_UPDATE(HttpMethod.PUT, "/api/imports/users/drafts/{draftId}", ImportType.USERS, Operation.DRAFT_UPDATE),
	USER_DRAFT_PREVIEW(HttpMethod.POST, "/api/imports/users/drafts/{draftId}/previews", ImportType.USERS, Operation.DRAFT_PREVIEW),
	USER_PREVIEW_READ(HttpMethod.GET, "/api/imports/users/previews/{previewId}", ImportType.USERS, Operation.PREVIEW_READ),
	USER_PREVIEW_DRAFT(HttpMethod.POST, "/api/imports/users/previews/{previewId}/drafts", ImportType.USERS, Operation.PREVIEW_DRAFT),
	USER_PREVIEW_REVALIDATION(HttpMethod.POST, "/api/imports/users/previews/{previewId}/revalidations", ImportType.USERS, Operation.PREVIEW_REVALIDATION),
	USER_PREVIEW_CONFIRMATION(HttpMethod.POST, "/api/imports/users/previews/{previewId}/confirmations", ImportType.USERS, Operation.PREVIEW_CONFIRMATION),
	ORGANISATION_WORKFLOW(HttpMethod.GET, "/api/imports/organisation/workflow", ImportType.ORGANISATION, Operation.WORKFLOW),
	ORGANISATION_DRAFT_CREATE(HttpMethod.POST, "/api/imports/organisation/drafts", ImportType.ORGANISATION, Operation.DRAFT_CREATE),
	ORGANISATION_DRAFT_READ(HttpMethod.GET, "/api/imports/organisation/drafts/{draftId}", ImportType.ORGANISATION, Operation.DRAFT_READ),
	ORGANISATION_DRAFT_UPDATE(HttpMethod.PUT, "/api/imports/organisation/drafts/{draftId}", ImportType.ORGANISATION, Operation.DRAFT_UPDATE),
	ORGANISATION_DRAFT_PREVIEW(HttpMethod.POST, "/api/imports/organisation/drafts/{draftId}/previews", ImportType.ORGANISATION, Operation.DRAFT_PREVIEW),
	ORGANISATION_PREVIEW_READ(HttpMethod.GET, "/api/imports/organisation/previews/{previewId}", ImportType.ORGANISATION, Operation.PREVIEW_READ),
	ORGANISATION_PREVIEW_DRAFT(HttpMethod.POST, "/api/imports/organisation/previews/{previewId}/drafts", ImportType.ORGANISATION, Operation.PREVIEW_DRAFT),
	ORGANISATION_PREVIEW_REVALIDATION(HttpMethod.POST, "/api/imports/organisation/previews/{previewId}/revalidations", ImportType.ORGANISATION, Operation.PREVIEW_REVALIDATION),
	ORGANISATION_PREVIEW_CONFIRMATION(HttpMethod.POST, "/api/imports/organisation/previews/{previewId}/confirmations", ImportType.ORGANISATION, Operation.PREVIEW_CONFIRMATION);

	public enum Operation {
		WORKFLOW,
		DRAFT_CREATE,
		DRAFT_READ,
		DRAFT_UPDATE,
		DRAFT_PREVIEW,
		PREVIEW_READ,
		PREVIEW_DRAFT,
		PREVIEW_REVALIDATION,
		PREVIEW_CONFIRMATION
	}

	private final PathPatternRequestMatcher matcher;
	private final ImportType importType;
	private final Operation kind;

	ImportRoute(HttpMethod method, String path, ImportType importType, Operation kind) {
		this.matcher = PathPatternRequestMatcher.pathPattern(method, path);
		this.importType = importType;
		this.kind = kind;
	}

	public static ImportRoute match(HttpServletRequest request) {
		for (ImportRoute route : values()) {
			if (route.matcher.matches(request)) {
				return route;
			}
		}
		return null;
	}

	public ImportType importType() {
		return importType;
	}

	public Map<String, String> variables(HttpServletRequest request) {
		return matcher.matcher(request).getVariables();
	}

	public Operation kind() {
		return kind;
	}

	public boolean requiresEmptyBody() {
		return switch (kind) {
			case DRAFT_PREVIEW, PREVIEW_DRAFT, PREVIEW_REVALIDATION, PREVIEW_CONFIRMATION -> true;
			default -> false;
		};
	}

	public boolean requiresIfMatch() {
		return switch (kind) {
			case DRAFT_UPDATE, DRAFT_PREVIEW, PREVIEW_DRAFT, PREVIEW_REVALIDATION, PREVIEW_CONFIRMATION -> true;
			default -> false;
		};

	}

	public boolean confirmation() {
		return kind == Operation.PREVIEW_CONFIRMATION;
	}
}
