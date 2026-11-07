package com.jm.simpleorgchart.api;

import java.util.Set;

/** Redacts organisation-import route parameters in both MVC and security error envelopes. */
public final class ApiErrorPath {

	private static final String DRAFTS = "/api/organisation-import-drafts";
	private static final String PREVIEWS = "/api/organisation-import-previews";
	private static final String WORKFLOW = "/api/organisation-import-workflow";

	private ApiErrorPath() {
	}

	public static String sanitize(String path) {
		if (path == null) {
			return null;
		}
		if (path.equals(DRAFTS) || path.startsWith(DRAFTS + "/")) {
			return template(path, DRAFTS, "{draftId}", Set.of("resolutions", "previews"));
		}
		if (path.equals(PREVIEWS) || path.startsWith(PREVIEWS + "/")) {
			return template(path, PREVIEWS, "{previewId}", Set.of("drafts", "revalidations", "confirmation"));
		}
		if (path.equals(WORKFLOW) || path.startsWith(WORKFLOW + "/")) {
			return WORKFLOW;
		}
		return path;
	}

	private static String template(String path, String collection, String parameter, Set<String> actions) {
		if (path.equals(collection)) {
			return collection;
		}
		String result = collection + "/" + parameter;
		String[] segments = path.substring(collection.length() + 1).split("/", -1);
		return segments.length == 2 && actions.contains(segments[1]) ? result + "/" + segments[1] : result;
	}
}
